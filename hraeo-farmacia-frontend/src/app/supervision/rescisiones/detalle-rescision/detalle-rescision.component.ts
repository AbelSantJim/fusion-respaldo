import { ChangeDetectorRef, Component, EventEmitter, Input, OnChanges, OnDestroy, Output, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { Subscription } from 'rxjs';
import { CampoFechaComponent } from '../../seguimiento/comun/campo-fecha/campo-fecha.component';
import { DocumentoRescisionComponent } from '../documento-rescision/documento-rescision.component';
import { RescisionService } from '../rescision.service';
import {
  AREAS_RESCISION, AreaRescision, DOCUMENTOS_RESCISION, ESTATUS_RESCISION, EtapaRescision, PasoRescision, Rescision,
  TipoDocumentoRescision
} from '../rescision.models';
import { fechaTexto, hoyIso, mensajeError, registroTexto } from '../../seguimiento/seguimiento-utilidades';
import { firmaGuardada, guardarFirma } from '../rescision-utilidades';
import { Session } from '../../../auth/session';

/**
 * Modal de una rescisión: en qué paso va el trámite (los pasos de su flujo, formalizado o no), el formulario del paso
 * que le toca al área de la pantalla, la cancelación (solo Farmacia), las faltas con que se inició y el historial.
 * Lo usan Rescisión de contratos (Farmacia) y las pantallas de Recursos Materiales y de Jurídico. Las ligas a pedidos y
 * sanciones solo se muestran a Farmacia: RM y Jurídico no tienen acceso al resto de la plataforma.
 */
@Component({
  selector: 'app-detalle-rescision',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, CampoFechaComponent, DocumentoRescisionComponent],
  templateUrl: './detalle-rescision.component.html',
  styleUrl: './detalle-rescision.component.scss'
})
export class DetalleRescisionComponent implements OnChanges, OnDestroy {
  private readonly session = inject(Session);
  @Input({ required: true }) rescisionId!: number;
  @Input() area: AreaRescision = 'FARMACIA';
  @Output() cerrar = new EventEmitter<void>();
  /** Se registró un paso o se canceló: la lista de fuera se vuelve a cargar. */
  @Output() cambio = new EventEmitter<Rescision>();

  private readonly servicio = inject(RescisionService);
  private readonly cdr = inject(ChangeDetectorRef);
  private subs = new Subscription();

  readonly fechaTexto = fechaTexto;
  readonly registroTexto = registroTexto;
  readonly estatus = ESTATUS_RESCISION;
  readonly areas = AREAS_RESCISION;
  readonly hoy = hoyIso();
  readonly documentos = DOCUMENTOS_RESCISION;

  rescision: Rescision | null = null;
  cargando = true;
  guardando = false;
  error: string | null = null;
  aviso: string | null = null;
  /** Paso que se está capturando (el siguiente o, al corregir, el actual); null = sin formulario abierto. */
  capturando: EtapaRescision | null = null;
  cancelando = false;
  verFaltas = false;
  /** Documento en Word abierto (solicitud, acta u oficio de entrega); null = ninguno. */
  documentoAbierto: TipoDocumentoRescision | null = null;

  form = this.formularioVacio();
  formCancelar = { motivo: '', ...firmaGuardada(this.session, 'FARMACIA') };

  ngOnChanges(): void {
    this.cargar();
  }

  ngOnDestroy(): void {
    this.subs.unsubscribe();
  }

  get esFarmacia(): boolean {
    return this.area === 'FARMACIA';
  }

  /** El siguiente paso le toca a esta pantalla. */
  get meToca(): boolean {
    const r = this.rescision?.resumen;
    return !!r && r.estatus === 'EN_PROCESO' && r.siguienteArea === this.area;
  }

  /** El último paso registrado es de esta área (se puede corregir); el inicio no se corrige. */
  get puedeCorregir(): boolean {
    const r = this.rescision;
    if (!r || r.resumen.estatus === 'CANCELADA' || r.resumen.etapa === 'INICIADA') return false;
    return this.pasoDe(r.resumen.etapa)?.area === this.area;
  }

  get pasoCapturado(): PasoRescision | null {
    return this.capturando ? this.pasoDe(this.capturando) : null;
  }

  get corrigiendo(): boolean {
    return !!this.capturando && this.capturando === this.rescision?.resumen.etapa;
  }

  pasoDe(etapa: EtapaRescision): PasoRescision | null {
    return this.rescision?.pasos.find(p => p.etapa === etapa) ?? null;
  }

  /**
   * El Word del paso (solicitud de rescisión, acta u oficio de entrega a RM): solo Farmacia y mientras la rescisión no
   * esté cancelada.
   */
  documentoDe(etapa: EtapaRescision): TipoDocumentoRescision | null {
    if (!this.esFarmacia || this.rescision?.resumen.estatus === 'CANCELADA') return null;
    const tipo = (Object.keys(DOCUMENTOS_RESCISION) as TipoDocumentoRescision[])
      .find(t => DOCUMENTOS_RESCISION[t].etapa === etapa);
    return tipo ?? null;
  }

  icono(p: PasoRescision): string {
    if (p.estado === 'HECHO') return '✓';
    if (p.estado === 'ACTUAL') return '▸';
    return '○';
  }

  abrirCaptura(etapa: EtapaRescision): void {
    this.capturando = etapa;
    this.cancelando = false;
    this.form = this.formularioVacio();
    if (etapa === this.rescision?.resumen.etapa) {
      // Corrección: parte de lo último registrado en ese paso
      const ultimo = [...(this.rescision?.eventos ?? [])].reverse().find(e => e.etapa === etapa);
      if (ultimo) {
        this.form.fecha = ultimo.fecha;
        this.form.documento = ultimo.documento ?? '';
        this.form.destinatario = ultimo.destinatario ?? '';
      }
    }
    this.error = null;
  }

  registrar(): void {
    const paso = this.pasoCapturado;
    if (!paso || !this.rescision) return;
    this.guardando = true;
    this.error = null;
    const f = this.form;
    this.subs.add(this.servicio.avanzar(this.area, this.rescisionId, {
      etapa: paso.etapa, fecha: f.fecha, nombre: f.nombre, oficina: f.oficina || null,
      confirmado: f.confirmado, documento: paso.pideDocumento ? f.documento : null,
      destinatario: paso.pideDestinatario ? f.destinatario : null, comentario: f.comentario || null
    }).subscribe({
      next: r => {
        guardarFirma(this.session, this.area, f.nombre, f.oficina);
        this.aviso = `Se registró «${paso.etiqueta}»${r.resumen.estatus === 'RESCINDIDO' ? '. El contrato quedó rescindido.' : '.'}`;
        this.terminar(r);
      },
      error: (e: HttpErrorResponse) => this.fallo(e, 'No se pudo registrar el paso.')
    }));
  }

  cancelarRescision(): void {
    this.guardando = true;
    this.error = null;
    const f = this.formCancelar;
    this.subs.add(this.servicio.cancelar(this.rescisionId, {
      nombre: f.nombre, oficina: f.oficina || null, motivo: f.motivo
    }).subscribe({
      next: r => {
        guardarFirma(this.session, 'FARMACIA', f.nombre, f.oficina);
        this.aviso = 'Se canceló la rescisión. Su historial se conserva y el contrato puede iniciar otra.';
        this.terminar(r);
      },
      error: (e: HttpErrorResponse) => this.fallo(e, 'No se pudo cancelar la rescisión.')
    }));
  }

  private terminar(r: Rescision): void {
    this.rescision = r;
    this.guardando = false;
    this.capturando = null;
    this.cancelando = false;
    this.cambio.emit(r);
    this.cdr.markForCheck();
  }

  private fallo(e: HttpErrorResponse, porDefecto: string): void {
    this.error = mensajeError(e, porDefecto);
    this.guardando = false;
    this.cdr.markForCheck();
  }

  private cargar(): void {
    this.cargando = true;
    this.error = null;
    this.subs.add(this.servicio.getRescision(this.area, this.rescisionId).subscribe({
      next: r => {
        this.rescision = r;
        this.cargando = false;
        this.cdr.markForCheck();
      },
      error: (e: HttpErrorResponse) => {
        this.error = mensajeError(e, 'No se pudo abrir la rescisión.');
        this.cargando = false;
        this.cdr.markForCheck();
      }
    }));
  }

  private formularioVacio() {
    return { fecha: hoyIso(), documento: '', destinatario: '', confirmado: false, comentario: '', ...firmaGuardada(this.session, this.area) };
  }
}
