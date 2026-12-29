import { ChangeDetectorRef, Component, EventEmitter, Input, OnChanges, OnDestroy, Output, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { Observable, Subscription } from 'rxjs';
import { CampoFechaComponent } from '../comun/campo-fecha/campo-fecha.component';
import {
  AreaSancion, AvanceSancion, EtapaSancion, Expediente, FormaPago, MedioReporte, PRIMER_PASO_RM, ULTIMO_PASO, etapaInfo
} from '../seguimiento.models';
import { montoCalculado } from '../seguimiento.models';
import { dinero, fechaTexto, hoyIso, mensajeError } from '../seguimiento-utilidades';
import { Session } from '../../../auth/session';
import { guardarFirma, leerFirma } from '../firma';


/**
 * Formulario para registrar el siguiente paso de una sanción (o corregir el actual). Lo usan Farmacia (cualquier paso;
 * queda registrado que fue Farmacia) y Recursos Materiales (pasos 3 a 6). Del paso 3 en adelante pide la casilla de
 * confirmación; siempre pide nombre y oficina, y acepta observaciones.
 */
@Component({
  selector: 'app-formulario-paso',
  standalone: true,
  imports: [CommonModule, FormsModule, CampoFechaComponent],
  templateUrl: './formulario-paso.component.html',
  styleUrl: './formulario-paso.component.scss'
})
export class FormularioPasoComponent implements OnChanges, OnDestroy {
  @Input({ required: true }) expediente!: Expediente;
  @Input({ required: true }) area!: AreaSancion;
  /** Hace la llamada al backend (cada pantalla usa su propia API). */
  @Input({ required: true }) enviar!: (avance: AvanceSancion) => Observable<Expediente>;
  /** Mostrar el botón Cancelar (en el expediente de Farmacia el formulario se abre y se cierra). */
  @Input() cancelable = true;
  @Output() guardado = new EventEmitter<Expediente>();
  @Output() cancelar = new EventEmitter<void>();

  private readonly cdr = inject(ChangeDetectorRef);
  private readonly session = inject(Session);
  private sub?: Subscription;

  readonly dinero = dinero;

  /** Cálculo de Farmacia: la pena o la deducción, según el tipo de oficio. */
  get calculo(): number {
    return montoCalculado(this.expediente);
  }
  readonly fechaTexto = fechaTexto;
  readonly hoy = hoyIso();

  guardando = false;
  error: string | null = null;
  form = this.formVacio(null);
  /** Se pidió guardar un monto final menor que el cálculo de Farmacia: falta que la persona lo confirme. */
  confirmandoMonto = false;
  /** La persona ya confirmó ese monto menor (se olvida si cambia el monto o el paso). */
  private montoMenorAceptado = false;

  ngOnChanges(): void {
    this.form = this.formVacio(this.opciones[0]?.codigo ?? null);
    this.cambiarEtapa();
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
  }

  /** Lo registra un área distinta de Farmacia (RM o RF): pide oficina. */
  get esRm(): boolean {
    return this.area !== 'FARMACIA';
  }

  /**
   * Lo que se puede registrar ahora: el paso siguiente y la corrección del actual. RM, solo los pasos 3 a 5; RF, solo
   * el 6 (el pago).
   */
  get opciones(): { codigo: EtapaSancion; texto: string }[] {
    const e = this.expediente;
    if (!e) return [];
    const corregir = { codigo: e.etapa, texto: 'Corregir: ' + etapaInfo(e.etapa).etiqueta };
    const lista: { codigo: EtapaSancion; texto: string }[] = (() => {
      switch (e.etapa) {
        case 'OFICIO_EMITIDO': return [{ codigo: 'ENVIADO_RM' as EtapaSancion, texto: 'Se envió el oficio a Recursos Materiales' }, corregir];
        case 'ENVIADO_RM': return [{ codigo: 'RECIBIDO_RM' as EtapaSancion, texto: 'Recursos Materiales recibió el oficio' }, corregir];
        case 'RECIBIDO_RM': return [{ codigo: 'OFICIO_RM' as EtapaSancion, texto: 'Recursos Materiales elaboró su oficio para el proveedor' }, corregir];
        case 'OFICIO_RM': return [{ codigo: 'NOTIFICADA' as EtapaSancion, texto: 'Se le hizo llegar el oficio al proveedor' }, corregir];
        case 'NOTIFICADA': return [{ codigo: 'PAGADA' as EtapaSancion, texto: 'El proveedor pagó' },
                                   { codigo: 'NO_PAGADA' as EtapaSancion, texto: 'El proveedor no ha pagado (obligación pendiente)' }, corregir];
        case 'PAGADA': return [corregir, { codigo: 'NO_PAGADA' as EtapaSancion, texto: 'Corregir: Obligación pendiente (no ha pagado)' }];
        // Obligación pendiente: cuando el proveedor pague se registra el pago (no es una corrección)
        case 'NO_PAGADA': return [{ codigo: 'PAGADA' as EtapaSancion, texto: 'El proveedor ya pagó' }, corregir];
      }
    })();
    if (this.area === 'RECURSOS_MATERIALES') {
      return lista.filter(o => etapaInfo(o.codigo).paso >= PRIMER_PASO_RM && etapaInfo(o.codigo).paso < ULTIMO_PASO);
    }
    if (this.area === 'RECURSOS_FINANCIEROS') return lista.filter(o => etapaInfo(o.codigo).paso === ULTIMO_PASO);
    return lista;
  }

  get pideConfirmacion(): boolean {
    return !!this.form.etapa && etapaInfo(this.form.etapa).paso >= PRIMER_PASO_RM;
  }

  get esCorreccion(): boolean {
    const pagoPosterior = this.expediente.etapa === 'NO_PAGADA' && this.form.etapa === 'PAGADA';
    return !!this.form.etapa && !pagoPosterior && etapaInfo(this.form.etapa).paso === etapaInfo(this.expediente.etapa).paso;
  }

  /** Texto de la casilla de confirmación de cada paso. */
  get textoConfirmacion(): string {
    switch (this.form.etapa) {
      case 'RECIBIDO_RM': return 'Confirmo que Recursos Materiales recibió el oficio y que esta información es correcta.';
      case 'NOTIFICADA': return 'Confirmo que se le hizo llegar al proveedor el oficio de sanción.';
      case 'PAGADA': return 'Confirmo que Recursos Financieros verificó el pago con estos datos.';
      case 'NO_PAGADA': return 'Confirmo que el proveedor no ha pagado: queda como obligación pendiente.';
      default: return 'Confirmo que esta información es correcta.';
    }
  }

  /** Paso 4 con un monto final menor que el cálculo de Farmacia. */
  get montoMenor(): boolean {
    const f = this.form;
    return f.etapa === 'OFICIO_RM' && f.montoFinal != null && f.montoFinal < this.calculo;
  }

  /** Diferencia entre el cálculo de Farmacia y el monto final capturado, en pesos y en %. */
  get diferencia(): { pesos: number; porcentaje: number } {
    const sugerido = this.calculo;
    const pesos = sugerido - (this.form.montoFinal ?? 0);
    return { pesos, porcentaje: sugerido > 0 ? Math.round((pesos / sugerido) * 100) : 0 };
  }

  /** El monto cambió: hay que volver a confirmar si sigue siendo menor. */
  montoCambiado(): void {
    this.montoMenorAceptado = false;
    this.confirmandoMonto = false;
  }

  /** «Sí, guardar con este monto». */
  aceptarMontoMenor(): void {
    this.montoMenorAceptado = true;
    this.confirmandoMonto = false;
    this.guardar();
  }

  /** Al cambiar de etapa, precarga los datos actuales si es una corrección. */
  cambiarEtapa(): void {
    this.montoCambiado();
    const e = this.expediente;
    const etapa = this.form.etapa;
    const { nombre, oficina } = this.form;
    this.form = this.formVacio(etapa);
    Object.assign(this.form, { nombre, oficina });
    if (!e || !etapa || etapa !== e.etapa) return;
    switch (etapa) {
      case 'OFICIO_EMITIDO': Object.assign(this.form, { fecha: e.fechaOficioFarmacia, oficio: e.oficioFarmacia }); break;
      case 'ENVIADO_RM': Object.assign(this.form, { fecha: e.fechaReporte, reportadoA: e.reportadoA ?? '',
        medio: e.medioReporte ?? 'CORREO', correo: e.correoReporte ?? '' }); break;
      case 'RECIBIDO_RM': this.form.fecha = e.fechaRecepcionRm; break;
      case 'OFICIO_RM': Object.assign(this.form, { fecha: e.fechaOficioRm, oficio: e.oficioRm ?? '', montoFinal: e.montoFinal }); break;
      case 'NOTIFICADA': Object.assign(this.form, { fecha: e.fechaNotificacion, datosDeposito: !!e.datosDepositoEnviados }); break;
      case 'PAGADA': Object.assign(this.form, { fecha: e.fechaResolucion, formaPago: e.formaPago ?? 'DEPOSITO',
        montoPagado: e.montoPagado, referencia: e.referenciaPago ?? '', cuenta: e.cuentaDeposito ?? '',
        banco: e.bancoReceptor ?? '', factura: e.facturaDescuento ?? '' }); break;
      case 'NO_PAGADA': Object.assign(this.form, { fecha: e.fechaResolucion, motivo: e.motivoNoPago ?? '' }); break;
    }
  }

  guardar(): void {
    const f = this.form;
    if (!f.etapa) return;
    if (this.montoMenor && !this.montoMenorAceptado) {
      this.confirmandoMonto = true;
      return;
    }
    this.guardando = true;
    this.error = null;
    const avance: AvanceSancion = {
      etapa: f.etapa, fecha: f.fecha ?? '', nombre: f.nombre, oficina: f.oficina || null,
      confirmado: f.confirmado, comentario: f.comentario || null,
      oficio: f.oficio || null, reportadoA: f.reportadoA || null,
      medio: f.etapa === 'ENVIADO_RM' ? f.medio : null, correo: f.medio === 'CORREO' ? f.correo || null : null,
      montoFinal: f.montoFinal, datosDeposito: f.datosDeposito,
      formaPago: f.etapa === 'PAGADA' ? f.formaPago : null, montoPagado: f.montoPagado, referencia: f.referencia || null,
      cuenta: f.cuenta || null, banco: f.banco || null, factura: f.factura || null, motivo: f.motivo || null
    };
    this.sub?.unsubscribe();
    this.sub = this.enviar(avance).subscribe({
      next: e => {
        this.guardando = false;
        guardarFirma(this.session, this.area, f.nombre, f.oficina);
        this.guardado.emit(e);
      },
      error: (err: HttpErrorResponse) => {
        this.error = mensajeError(err, 'No se pudo registrar el paso.');
        this.guardando = false;
        this.cdr.markForCheck();
      }
    });
  }

  private formVacio(etapa: EtapaSancion | null) {
    return {
      etapa, fecha: hoyIso() as string | null, ...this.firmaGuardada(), confirmado: false, comentario: '',
      oficio: '', reportadoA: '', medio: 'CORREO' as MedioReporte, correo: '', montoFinal: null as number | null,
      datosDeposito: false, formaPago: 'DEPOSITO' as FormaPago, montoPagado: null as number | null, referencia: '',
      cuenta: '', banco: '', factura: '', motivo: ''
    };
  }

  private firmaGuardada(): { nombre: string; oficina: string } {
    return leerFirma(this.session, this.area);
  }
}
