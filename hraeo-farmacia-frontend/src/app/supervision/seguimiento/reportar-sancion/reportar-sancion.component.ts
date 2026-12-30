import { ChangeDetectorRef, Component, EventEmitter, Input, OnChanges, OnDestroy, Output, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { CampoFechaComponent } from '../comun/campo-fecha/campo-fecha.component';
import { HttpErrorResponse } from '@angular/common/http';
import { Subscription } from 'rxjs';
import { Session } from '../../../auth/session';
import { guardarFirma, leerFirma } from '../firma';
import { SeguimientoService } from '../seguimiento.service';
import { SancionPedido } from '../../pedidos/pedidos-api';
import { Expediente, TIPOS_OFICIO, TipoOficio } from '../seguimiento.models';
import { dinero, fechaTexto, hoyIso, mensajeError } from '../seguimiento-utilidades';

/**
 * Paso 1: Farmacia emite un oficio (número y fecha): el de pena, uno por orden de suministro, de lo que llegó tarde
 * (cuando la orden se cerró: llegó completa, se canceló o se acabó la prórroga), o el de deductiva del pedido (lo que
 * faltaba de las órdenes decididas el día de decisión). Crea el expediente de ese tipo y congela el cálculo por
 * clave, que es lo que verá Recursos Materiales; el monto final lo decide RM después. El envío a RM es el paso 2.
 */
@Component({
  selector: 'app-reportar-sancion',
  standalone: true,
  imports: [CommonModule, FormsModule, CampoFechaComponent],
  templateUrl: './reportar-sancion.component.html',
  styleUrl: './reportar-sancion.component.scss'
})
export class ReportarSancionComponent implements OnChanges, OnDestroy {
  @Input({ required: true }) pedidoId!: number;
  @Input() folio: string | null = null;
  @Input() tipo: TipoOficio = 'ATRASO';
  /** Orden de suministro del oficio de pena; no aplica en el de deductiva. */
  @Input() orden: string | null = null;
  @Output() cerrar = new EventEmitter<void>();
  @Output() reportado = new EventEmitter<Expediente>();

  private readonly session = inject(Session);
  private readonly seguimiento = inject(SeguimientoService);
  private readonly cdr = inject(ChangeDetectorRef);
  private subs = new Subscription();

  readonly dinero = dinero;
  readonly fechaTexto = fechaTexto;
  readonly hoy = hoyIso();
  readonly tiposOficio = TIPOS_OFICIO;

  sancion: SancionPedido | null = null;
  cargando = true;
  guardando = false;
  error: string | null = null;

  form = { oficio: '', fecha: hoyIso(), ...leerFirma(this.session, 'FARMACIA'), comentario: '' };

  ngOnChanges(): void {
    this.cargando = true;
    this.error = null;
    this.subs.add(this.seguimiento.getSancion(this.pedidoId, this.tipo, this.tipo === 'ATRASO' ? this.orden : null).subscribe({
      next: s => { this.sancion = s; this.cargando = false; this.cdr.markForCheck(); },
      error: (e: HttpErrorResponse) => {
        this.error = mensajeError(e, 'No se pudo calcular la sanción del pedido.');
        this.cargando = false;
        this.cdr.markForCheck();
      }
    }));
  }

  ngOnDestroy(): void {
    this.subs.unsubscribe();
  }

  guardar(): void {
    this.guardando = true;
    this.error = null;
    const f = this.form;
    this.subs.add(this.seguimiento.reportar({
      pedidoId: this.pedidoId, oficio: f.oficio, fecha: f.fecha, nombre: f.nombre, oficina: f.oficina || null,
      comentario: f.comentario || null, tipo: this.tipo,
      ordenSuministro: this.tipo === 'ATRASO' ? this.orden : null
    }).subscribe({
      next: expediente => {
        this.guardando = false;
        guardarFirma(this.session, 'FARMACIA', f.nombre, f.oficina);
        this.reportado.emit(expediente);
      },
      error: (e: HttpErrorResponse) => {
        this.error = mensajeError(e, 'No se pudo registrar el reporte.');
        this.guardando = false;
        this.cdr.markForCheck();
      }
    }));
  }
}
