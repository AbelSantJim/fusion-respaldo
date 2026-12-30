import { ChangeDetectorRef, Component, EventEmitter, Input, OnChanges, OnDestroy, Output, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { CampoFechaComponent } from '../comun/campo-fecha/campo-fecha.component';
import { HttpErrorResponse } from '@angular/common/http';
import { Subscription } from 'rxjs';
import { SeguimientoService } from '../seguimiento.service';
import { DatosOficio, EncabezadoOficio, TIPOS_OFICIO, TipoOficio } from '../seguimiento.models';
import { dinero, fechaTexto, mensajeError } from '../seguimiento-utilidades';

/**
 * Oficio en Word con el formato que Farmacia envía a Recursos Materiales: el de pena (uno por orden de suministro) o el
 * de deductiva del pedido (lo que no llegó de las órdenes decididas). La plataforma propone el encabezado y la tabla, sin
 * montos de sanción (RM los consulta y decide). La tabla lleva los días reales de atraso; Farmacia puede corregir la
 * fecha de entrega de cada renglón (la que capturó ella) y los días se vuelven a contar desde la fecha límite. Farmacia
 * ajusta los textos, descarga el .docx y lo revisa antes de firmarlo.
 */
@Component({
  selector: 'app-oficio-word',
  standalone: true,
  imports: [CommonModule, FormsModule, CampoFechaComponent],
  templateUrl: './oficio-word.component.html',
  styleUrl: './oficio-word.component.scss'
})
export class OficioWordComponent implements OnChanges, OnDestroy {
  @Input({ required: true }) pedidoId!: number;
  @Input() folio: string | null = null;
  @Input() tipo: TipoOficio = 'ATRASO';
  /** El oficio ya emitido que se vuelve a descargar (desde su expediente); null = el que falta por emitir. */
  @Input() expedienteId: number | null = null;
  /** Orden de suministro del oficio de pena que falta por emitir (con expediente, la da el expediente). */
  @Input() orden: string | null = null;
  @Output() cerrar = new EventEmitter<void>();

  private readonly seguimiento = inject(SeguimientoService);
  private readonly cdr = inject(ChangeDetectorRef);
  private subs = new Subscription();

  readonly dinero = dinero;
  readonly fechaTexto = fechaTexto;
  readonly tiposOficio = TIPOS_OFICIO;

  datos: DatosOficio | null = null;
  form: EncabezadoOficio | null = null;
  /** Fecha de entrega de cada renglón: la del ERP o la que capturó Farmacia. */
  fechas: (string | null)[] = [];
  cargando = true;
  descargando = false;
  error: string | null = null;
  /** Nombre del archivo recién descargado: mientras no sea null se muestra la alerta de revisión encima del oficio. */
  descargado: string | null = null;

  ngOnChanges(): void {
    this.cargando = true;
    this.error = null;
    this.descargado = null;
    this.subs.add(this.seguimiento.getDatosOficio(this.pedidoId, this.tipo, this.expedienteId, this.orden).subscribe({
      next: d => {
        this.datos = d;
        this.form = { ...d.encabezado };
        this.fechas = d.renglones.map(r => r.fechaEntrega);
        this.cargando = false;
        this.cdr.markForCheck();
      },
      error: (e: HttpErrorResponse) => {
        this.error = mensajeError(e, 'No se pudieron obtener los datos del oficio.');
        this.cargando = false;
        this.cdr.markForCheck();
      }
    }));
  }

  ngOnDestroy(): void {
    this.subs.unsubscribe();
  }

  /** La orden de suministro del oficio de pena (de la tabla: todos sus renglones son de la misma). */
  get ordenDelOficio(): string | null {
    return this.orden ?? this.datos?.renglones.find(r => r.ordenSuministro)?.ordenSuministro ?? null;
  }

  /** El número sugerido trae ___ en lugar del consecutivo. */
  get faltaConsecutivo(): boolean {
    return !!this.form?.numero.includes('_');
  }

  /** Días de atraso del renglón con la fecha de entrega que se ve (la capturada por Farmacia, si la cambió). */
  dias(i: number): number | null {
    const r = this.datos?.renglones[i];
    const fecha = this.fechas[i];
    if (!r) return null;
    if (!fecha || !r.fechaLimite) return r.diasSancion;
    return Math.max(0, Math.round((Date.parse(fecha) - Date.parse(r.fechaLimite)) / 86_400_000));
  }

  /** Farmacia cambió la fecha de entrega del renglón respecto a la del ERP. */
  cambiada(i: number): boolean {
    const original = this.datos?.renglones[i]?.fechaEntrega ?? null;
    return !!this.fechas[i] && this.fechas[i] !== original;
  }

  /** Vuelve a la fecha de entrega del ERP. */
  restaurarFecha(i: number): void {
    this.fechas[i] = this.datos?.renglones[i]?.fechaEntrega ?? null;
  }

  descargar(): void {
    if (!this.form || !this.datos) return;
    this.descargando = true;
    this.error = null;
    this.descargado = null;
    const orden = this.tipo === 'ATRASO' ? this.ordenDelOficio : null;
    const archivo = `Oficio ${this.tipo === 'DEDUCTIVA' ? 'deductiva' : 'sancion'} pedido ${this.datos.pedido || this.pedidoId}`
      + `${orden ? ' orden ' + orden : ''}.docx`;
    // Solo viajan las fechas que Farmacia cambió; null = la del ERP
    const fechasEntrega = this.fechas.map((f, i) => this.cambiada(i) ? f : null);
    const encabezado: EncabezadoOficio = { ...this.form,
                                           fechasEntrega: fechasEntrega.some(f => f) ? fechasEntrega : undefined };
    this.subs.add(this.seguimiento.descargarOficio(this.pedidoId, encabezado, this.tipo, this.expedienteId,
                                                   this.orden).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        const enlace = document.createElement('a');
        enlace.href = url;
        enlace.download = archivo;
        enlace.click();
        setTimeout(() => URL.revokeObjectURL(url), 1000);
        this.descargando = false;
        this.descargado = archivo;
        this.cdr.markForCheck();
        setTimeout(() => document.getElementById('oficio-revisar-ok')?.focus());
      },
      error: async (e: HttpErrorResponse) => {
        this.error = await errorDeBlob(e, 'No se pudo generar el oficio.');
        this.descargando = false;
        this.cdr.markForCheck();
      }
    }));
  }
}

/** Con responseType 'blob' el detalle del error llega como Blob: se lee para mostrar el mensaje del backend. */
export async function errorDeBlob(e: HttpErrorResponse, porDefecto: string): Promise<string> {
  if (e.error instanceof Blob) {
    try {
      const cuerpo = JSON.parse(await e.error.text());
      return cuerpo?.mensaje ?? porDefecto;
    } catch {
      return porDefecto;
    }
  }
  return mensajeError(e, porDefecto);
}
