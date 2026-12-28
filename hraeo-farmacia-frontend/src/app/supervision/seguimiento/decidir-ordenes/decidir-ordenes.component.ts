import { ChangeDetectorRef, Component, EventEmitter, Input, OnChanges, OnDestroy, Output, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { Subscription, concatMap, from } from 'rxjs';
import { SeguimientoService } from '../seguimiento.service';
import { DecisionRegistrada, OrdenSancion, situacionOrden } from '../seguimiento.models';
import { dinero, fechaTexto, mensajeError } from '../seguimiento-utilidades';

type Decision = 'SANCIONAR' | 'CANCELAR';

/** Una orden en el modal, con lo que se eligió para ella. */
interface Eleccion {
  orden: OrdenSancion;
  decision: Decision | null;
  comentario: string;
}

/**
 * Modal «Decidir órdenes»: las órdenes de suministro de un pedido de las que no llegó nada al llegar su día de decisión.
 * Por cada una se marca Cancelar (va al oficio de cancelación) o No cancelar (se sigue esperando la entrega; su oficio de
 * atraso sale cuando llegue) y se guardan juntas. Las que se dejan sin marcar siguen por decidir. En el backend, «No
 * cancelar» se guarda como SANCIONAR.
 * Con despues = true es «Cancelar orden»: una orden que se decidió esperar y sigue sin llegar. Solo se puede cancelar;
 * la decisión anterior queda en el historial, que se muestra.
 */
@Component({
  selector: 'app-decidir-ordenes',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './decidir-ordenes.component.html',
  styleUrl: './decidir-ordenes.component.scss'
})
export class DecidirOrdenesComponent implements OnChanges, OnDestroy {
  @Input({ required: true }) ordenes: OrdenSancion[] = [];
  /** Cancelar después una orden que se decidió esperar («no cancelar»). */
  @Input() despues = false;
  /** Cada orden guardada, en cuanto se guarda. */
  @Output() decidido = new EventEmitter<OrdenSancion>();
  @Output() cerrar = new EventEmitter<void>();

  private readonly servicio = inject(SeguimientoService);
  private readonly cdr = inject(ChangeDetectorRef);

  readonly dinero = dinero;
  readonly fechaTexto = fechaTexto;
  readonly situacion = situacionOrden;

  elecciones: Eleccion[] = [];
  guardando = false;
  error: string | null = null;
  /** Decisiones anteriores de las órdenes del modal (solo al cancelar después). */
  historial: DecisionRegistrada[] = [];
  private historialSub?: Subscription;

  ngOnChanges(): void {
    this.elecciones = this.ordenes.map(orden => ({ orden, decision: this.despues ? 'CANCELAR' : null, comentario: '' }));
    this.error = null;
    this.historial = [];
    this.historialSub?.unsubscribe();
    const p = this.primera;
    if (this.despues && p) {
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

  /** Historial de una orden, de la decisión más antigua a la más reciente. */
  historialDe(o: OrdenSancion): DecisionRegistrada[] {
    return this.historial.filter(d => d.ordenSuministro === o.ordenSuministro);
  }

  etiquetaDecision(d: DecisionRegistrada): string {
    return d.decision === 'CANCELAR' ? 'Cancelar' : 'No cancelar (seguir esperando)';
  }

  get primera(): OrdenSancion | undefined {
    return this.ordenes[0];
  }

  get marcadas(): Eleccion[] {
    return this.elecciones.filter(e => e.decision);
  }

  /** Las dos casillas se excluyen: marcar una desmarca la otra; volver a hacer clic la desmarca. */
  marcar(e: Eleccion, decision: Decision, marcada: boolean): void {
    e.decision = marcada ? decision : null;
    this.error = null;
  }

  nombreOrden(o: OrdenSancion): string {
    return o.ordenSuministro ? `Orden ${o.ordenSuministro}` : 'Renglones sin orden de suministro';
  }

  guardar(): void {
    const marcadas = this.marcadas;
    if (!marcadas.length) {
      this.error = 'Marca Cancelar o No cancelar en al menos una orden.';
      return;
    }
    const sinMotivo = marcadas.find(e => e.decision === 'CANCELAR' && !e.comentario.trim());
    if (sinMotivo) {
      this.error = `Escribe el motivo de la cancelación de ${this.nombreOrden(sinMotivo.orden).toLowerCase()}.`;
      return;
    }
    this.guardando = true;
    this.error = null;
    from(marcadas).pipe(
      concatMap(e => this.servicio.decidir({ pedidoId: e.orden.pedidoId, ordenSuministro: e.orden.ordenSuministro,
                                             decision: e.decision!, comentario: e.comentario.trim() || null }))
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
