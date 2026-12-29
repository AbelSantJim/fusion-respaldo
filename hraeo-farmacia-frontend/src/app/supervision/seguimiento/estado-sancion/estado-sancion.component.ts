import { ChangeDetectorRef, Component, EventEmitter, Input, OnChanges, OnDestroy, Output, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Subscription } from 'rxjs';
import { SeguimientoService } from '../seguimiento.service';
import { Expediente, FORMAS_PAGO, SancionPendiente, TIPOS_OFICIO, etapaInfo, montoCalculado } from '../seguimiento.models';
import { dinero, fechaTexto, mensajeError } from '../seguimiento-utilidades';
import { etiquetaPlazoSancion } from '../plazos';

/** Una etapa del recorrido de la sanción. Las pendientes no muestran líneas: solo su título. */
interface Etapa {
  titulo: string;
  estado: 'hecha' | 'actual' | 'pendiente';
  /** Solo la última: pagada (ok) o no pagada (mal). */
  tono?: 'ok' | 'mal';
  fecha: string | null;
  lineas: string[];
}

/**
 * Estado de la sanción de un pedido como línea de tiempo vertical de 7 pasos numerados (califica para sanción → oficio emitido →
 * enviado a RM → recibido por RM → oficio de RM → notificada → pago), para ver de un vistazo dónde va. Sin íconos:
 * cada paso muestra su número, su título, la fecha y una o dos líneas cortas. Recibe el pedido sin reportar o el id
 * del expediente.
 */
@Component({
  selector: 'app-estado-sancion',
  standalone: true,
  imports: [CommonModule],
  templateUrl: './estado-sancion.component.html',
  styleUrl: './estado-sancion.component.scss'
})
export class EstadoSancionComponent implements OnChanges, OnDestroy {
  /** Pedido con sanción todavía sin expediente. */
  @Input() pendiente: SancionPendiente | null = null;
  /** Expediente ya reportado. */
  @Input() expedienteId: number | null = null;
  @Output() cerrar = new EventEmitter<void>();
  @Output() abrirExpediente = new EventEmitter<number>();
  @Output() reportar = new EventEmitter<SancionPendiente>();

  private readonly seguimiento = inject(SeguimientoService);
  private readonly cdr = inject(ChangeDetectorRef);
  readonly tiposOficio = TIPOS_OFICIO;
  private sub?: Subscription;

  readonly dinero = dinero;
  readonly fechaTexto = fechaTexto;
  readonly etapaInfo = etapaInfo;

  expediente: Expediente | null = null;
  etapas: Etapa[] = [];
  cargando = false;
  error: string | null = null;

  ngOnChanges(): void {
    this.sub?.unsubscribe();
    this.error = null;
    this.expediente = null;
    if (this.expedienteId != null) {
      this.cargando = true;
      this.sub = this.seguimiento.getExpediente(this.expedienteId).subscribe({
        next: e => {
          this.expediente = e;
          this.etapas = this.desdeExpediente(e);
          this.cargando = false;
          this.cdr.markForCheck();
        },
        error: (e: HttpErrorResponse) => {
          this.error = mensajeError(e, 'No fue posible cargar la sanción.');
          this.cargando = false;
          this.cdr.markForCheck();
        }
      });
    } else if (this.pendiente) {
      this.etapas = this.desdePendiente(this.pendiente);
    }
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
  }

  get folioPedido(): string | null {
    return this.expediente?.pedidoFolio ?? this.pendiente?.folio ?? null;
  }

  get proveedor(): string | null {
    return this.expediente?.proveedor ?? this.pendiente?.proveedor ?? null;
  }

  get contrato(): string | null {
    return this.expediente?.contrato ?? this.pendiente?.contrato ?? null;
  }

  /** Número de la etapa actual (1–7) para el texto «Etapa N de 7». */
  get numeroActual(): number {
    const i = this.etapas.findIndex(e => e.estado === 'actual');
    return i >= 0 ? i + 1 : this.etapas.length;
  }

  get resuelta(): boolean {
    return this.etapas.length > 0 && this.etapas.every(e => e.estado === 'hecha');
  }

  // ---------------------------------------------------------------- Armado de las etapas

  private desdePendiente(p: SancionPendiente): Etapa[] {
    const plazo = etiquetaPlazoSancion(p.limiteNatural, p.diasMaximos);
    return [
      {
        titulo: 'Califica para sanción', estado: 'actual', fecha: null,
        lineas: [`Límite ${fechaTexto(p.limiteNatural)} · ${dias(p.diasAtraso)} de atraso · ${dinero(p.pena)}`,
                 ...(plazo ? [plazo.texto] : [])]
      },
      ...this.siguientes(null)
    ];
  }

  private desdeExpediente(e: Expediente): Etapa[] {
    return [
      {
        titulo: 'Califica para sanción', estado: 'hecha', fecha: null,
        lineas: [`Límite ${fechaTexto(e.fechaEntrega)} · ${dias(e.diasAtraso)} de atraso · ${dinero(montoCalculado(e))}`]
      },
      ...this.siguientes(e)
    ];
  }

  /** Pasos 2 a 7 (los 6 del expediente); sin expediente todos están pendientes. */
  private siguientes(e: Expediente | null): Etapa[] {
    const paso = e ? etapaInfo(e.etapa).paso : 0; // 1 oficio emitido … 6 resuelta
    // Sin expediente la etapa actual es «Califica para sanción»: las demás quedan pendientes
    const noPagada = e?.etapa === 'NO_PAGADA';
    // La obligación pendiente (no ha pagado) deja el paso 6 abierto: se cierra cuando pague
    const estado = (n: number): Etapa['estado'] => (noPagada && n === 6 ? 'actual'
      : paso >= n ? 'hecha' : e && paso === n - 1 ? 'actual' : 'pendiente');
    const hecho = (n: number, lineas: string[]) => (e && paso >= n ? lineas : []);
    return [
      { titulo: 'Oficio emitido por Farmacia', estado: estado(1), fecha: e?.fechaOficioFarmacia ?? null,
        lineas: hecho(1, [`Oficio ${e?.oficioFarmacia}`]) },
      { titulo: 'Enviado a Recursos Materiales', estado: estado(2), fecha: e?.fechaReporte ?? null,
        lineas: hecho(2, [`${e?.reportadoA ?? '—'} · ${e?.medioReporte === 'CORREO' ? 'por correo' : 'en físico'}`]) },
      { titulo: 'Recibido por Recursos Materiales', estado: estado(3), fecha: e?.fechaRecepcionRm ?? null, lineas: [] },
      { titulo: 'Oficio de Recursos Materiales', estado: estado(4), fecha: e?.fechaOficioRm ?? null,
        lineas: hecho(4, [`Oficio ${e?.oficioRm ?? '—'} · monto final ${dinero(e?.montoFinal)}`]) },
      { titulo: 'Notificada al proveedor', estado: estado(5), fecha: e?.fechaNotificacion ?? null, lineas: [] },
      {
        titulo: paso >= 6 ? (noPagada ? 'Obligación pendiente: el proveedor no ha pagado' : 'El proveedor pagó') : 'Pago del proveedor',
        estado: estado(6), tono: paso >= 6 ? (noPagada ? 'mal' : 'ok') : undefined,
        fecha: e?.fechaResolucion ?? null,
        lineas: hecho(6, noPagada ? [`Motivo: ${e?.motivoNoPago ?? '—'}`]
          : [`${dinero(e?.montoPagado)} · ${e?.formaPago ? FORMAS_PAGO[e.formaPago].toLowerCase() : ''}`])
      }
    ];
  }
}

function dias(n: number): string {
  return `${n} ${n === 1 ? 'día' : 'días'}`;
}
