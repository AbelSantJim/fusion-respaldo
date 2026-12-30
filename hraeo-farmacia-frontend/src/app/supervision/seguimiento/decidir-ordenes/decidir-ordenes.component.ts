import { ChangeDetectorRef, Component, EventEmitter, Input, OnChanges, OnDestroy, Output, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { Subscription, concatMap, from } from 'rxjs';
import { SeguimientoService } from '../seguimiento.service';
import {
  DIAS_PRORROGA_SUGERIDOS, DecisionRegistrada, OrdenSancion, TEXTO_EXCEDIO_PRORROGA, situacionOrden
} from '../seguimiento.models';
import { dinero, fechaTexto, mensajeError } from '../seguimiento-utilidades';
import { CampoFechaComponent } from '../comun/campo-fecha/campo-fecha.component';

type Decision = 'SANCIONAR' | 'CANCELAR';

/**
 * DECIDIR: órdenes en «¿Cancelar o esperar?». PRORROGA: cambiar la fecha de una orden con prórroga. CANCELAR: cancelar
 * una orden con prórroga.
 */
export type AccionDecision = 'DECIDIR' | 'PRORROGA' | 'CANCELAR';

/** Una orden en el modal, con lo que se eligió para ella. */
interface Eleccion {
  orden: OrdenSancion;
  decision: Decision | null;
  comentario: string;
  /** Con SANCIONAR: hasta qué fecha se espera ('aaaa-mm-dd'). */
  esperarHasta: string;
}

/** Atajos de la prórroga, en días desde hoy (45 es la que se sugiere). */
const ATAJOS = [15, 30, DIAS_PRORROGA_SUGERIDOS];
/** Lo más que se puede esperar una orden (como en el backend). */
const DIAS_MAXIMOS_PRORROGA = 365;

/**
 * Modal «Decidir órdenes» (28/12/2026, revisado el 30/12/2026): las órdenes de suministro de un pedido que no llegaron
 * completas al llegar su día de decisión. Por cada una se elige:
 * - Cancelar: lo que falta ya no se recibe.
 * - Esperar hasta una fecha (prórroga): se proponen 45 días y Farmacia elige la fecha final. Si para esa fecha no llega
 *   completa, se cancela sola («Excedió la prórroga de tiempo adicional»). En el backend es SANCIONAR con esperarHasta.
 * En los dos casos lo que falta hoy va al oficio de deductiva del pedido; el de pena (solo de lo que llegó tarde, también
 * en la prórroga) sale cuando la orden se cierra. Las que se dejan sin elegir siguen por decidir. Desde «Con prórroga» se
 * cambia la fecha o se cancela; la decisión anterior queda en el historial, que se muestra.
 */
@Component({
  selector: 'app-decidir-ordenes',
  standalone: true,
  imports: [CommonModule, FormsModule, CampoFechaComponent],
  templateUrl: './decidir-ordenes.component.html',
  styleUrl: './decidir-ordenes.component.scss'
})
export class DecidirOrdenesComponent implements OnChanges, OnDestroy {
  @Input({ required: true }) ordenes: OrdenSancion[] = [];
  @Input() accion: AccionDecision = 'DECIDIR';
  /** Cada orden guardada, en cuanto se guarda. */
  @Output() decidido = new EventEmitter<OrdenSancion>();
  @Output() cerrar = new EventEmitter<void>();

  private readonly servicio = inject(SeguimientoService);
  private readonly cdr = inject(ChangeDetectorRef);

  readonly dinero = dinero;
  readonly fechaTexto = fechaTexto;
  readonly situacion = situacionOrden;
  readonly atajos = ATAJOS;
  readonly diasSugeridos = DIAS_PRORROGA_SUGERIDOS;
  /** Primer día que se puede elegir (mañana) y el último. */
  readonly minimo = dentroDe(1);
  readonly maximo = dentroDe(DIAS_MAXIMOS_PRORROGA);

  elecciones: Eleccion[] = [];
  guardando = false;
  error: string | null = null;
  /** Decisiones anteriores de las órdenes del modal (las que ya tuvieron prórroga). */
  historial: DecisionRegistrada[] = [];
  private historialSub?: Subscription;

  ngOnChanges(): void {
    const inicial: Decision | null = this.accion === 'CANCELAR' ? 'CANCELAR' : this.accion === 'PRORROGA' ? 'SANCIONAR' : null;
    this.elecciones = this.ordenes.map(orden => ({ orden, decision: inicial, comentario: '', esperarHasta: '' }));
    this.error = null;
    this.historial = [];
    this.historialSub?.unsubscribe();
    const p = this.primera;
    if (p && this.ordenes.some(o => o.decision)) {
      const ordenes = new Set(this.ordenes.map(o => o.ordenSuministro));
      this.historialSub = this.servicio.getDecisiones(p.pedidoId).subscribe({
        next: lista => {
          this.historial = lista.filter(d => ordenes.has(d.ordenSuministro));
          this.cdr.markForCheck();
        },
        error: () => { this.historial = []; this.cdr.markForCheck(); }
      });
    }
  }

  ngOnDestroy(): void {
    this.historialSub?.unsubscribe();
  }

  get titulo(): string {
    switch (this.accion) {
      case 'PRORROGA': return 'Cambiar la fecha de la prórroga';
      case 'CANCELAR': return 'Cancelar orden de suministro';
      default: return 'Decidir órdenes de suministro';
    }
  }

  /** Historial de una orden, de la decisión más antigua a la más reciente. */
  historialDe(o: OrdenSancion): DecisionRegistrada[] {
    return this.historial.filter(d => d.ordenSuministro === o.ordenSuministro);
  }

  etiquetaDecision(d: DecisionRegistrada): string {
    if (d.decision === 'CANCELAR' && d.tipoCancelacion === 'EXCEDIO_PRORROGA') return `Cancelada: ${TEXTO_EXCEDIO_PRORROGA.toLowerCase()}`;
    return d.decision === 'CANCELAR' ? 'Cancelar'
      : d.esperarHasta ? `Esperar hasta el ${fechaTexto(d.esperarHasta)}` : 'Esperar';
  }

  get primera(): OrdenSancion | undefined {
    return this.ordenes[0];
  }

  get marcadas(): Eleccion[] {
    return this.elecciones.filter(e => e.decision);
  }

  /** Elegir una opción; volver a hacer clic en la elegida la quita (la orden sigue por decidir). */
  elegir(e: Eleccion, decision: Decision): void {
    e.decision = e.decision === decision && this.accion === 'DECIDIR' ? null : decision;
    // Al esperar se proponen 45 días; Farmacia puede elegir otra fecha
    if (e.decision === 'SANCIONAR' && !e.esperarHasta) e.esperarHasta = dentroDe(DIAS_PRORROGA_SUGERIDOS);
    this.error = null;
  }

  /** Atajo: hoy + n días. */
  sumar(e: Eleccion, dias: number): void {
    e.esperarHasta = dentroDe(dias);
    this.error = null;
  }

  esAtajo(e: Eleccion, dias: number): boolean {
    return e.esperarHasta === dentroDe(dias);
  }

  /** Días de hoy a la fecha elegida. */
  diasHasta(fecha: string): number {
    return Math.round((new Date(fecha + 'T00:00:00').getTime() - new Date(dentroDe(0) + 'T00:00:00').getTime()) / 86400000);
  }

  nombreOrden(o: OrdenSancion): string {
    return o.ordenSuministro ? `Orden ${o.ordenSuministro}` : 'Renglones sin orden de suministro';
  }

  guardar(): void {
    const marcadas = this.marcadas;
    if (!marcadas.length) {
      this.error = 'Elige Cancelar o Esperar en al menos una orden.';
      return;
    }
    const sinMotivo = marcadas.find(e => e.decision === 'CANCELAR' && !e.comentario.trim());
    if (sinMotivo) {
      this.error = `Escribe el motivo de la cancelación de ${this.nombreOrden(sinMotivo.orden).toLowerCase()}.`;
      return;
    }
    const sinFecha = marcadas.find(e => e.decision === 'SANCIONAR'
      && (!e.esperarHasta || e.esperarHasta < this.minimo || e.esperarHasta > this.maximo));
    if (sinFecha) {
      this.error = `Elige hasta qué fecha se espera ${this.nombreOrden(sinFecha.orden).toLowerCase()} `
        + `(de mañana a un año).`;
      return;
    }
    this.guardando = true;
    this.error = null;
    from(marcadas).pipe(
      concatMap(e => this.servicio.decidir({
        pedidoId: e.orden.pedidoId, ordenSuministro: e.orden.ordenSuministro, decision: e.decision!,
        comentario: e.comentario.trim() || null,
        esperarHasta: e.decision === 'SANCIONAR' ? e.esperarHasta : null
      }))
    ).subscribe({
      next: o => {
        // Lo guardado sale del modal: si algo falla después, se ve qué falta
        this.elecciones = this.elecciones.filter(e => e.orden.ordenSuministro !== o.ordenSuministro);
        this.decidido.emit(o);
        this.cdr.markForCheck();
      },
      error: (err: HttpErrorResponse) => {
        this.error = mensajeError(err, 'No fue posible guardar la decisión.');
        this.guardando = false;
        this.cdr.markForCheck();
      },
      complete: () => {
        this.guardando = false;
        if (!this.elecciones.length) this.cerrar.emit();
        this.cdr.markForCheck();
      }
    });
  }
}

/** Hoy + n días como 'aaaa-mm-dd' (fecha local). */
function dentroDe(dias: number): string {
  const d = new Date();
  d.setDate(d.getDate() + dias);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}
