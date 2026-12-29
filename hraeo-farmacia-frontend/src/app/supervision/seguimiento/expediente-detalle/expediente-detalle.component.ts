import { ChangeDetectorRef, Component, EventEmitter, Input, OnChanges, OnDestroy, Output, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { Subscription } from 'rxjs';
import { SeguimientoService } from '../seguimiento.service';
import { AvanceSancion, Expediente, TIPOS_OFICIO, etapaInfo, montoCalculado } from '../seguimiento.models';
import { dinero, fechaTexto, mensajeError } from '../seguimiento-utilidades';
import { OficioWordComponent } from '../oficio-word/oficio-word.component';
import { DesgloseClavesComponent } from '../desglose-claves/desglose-claves.component';
import { LineaPasosComponent } from '../linea-pasos/linea-pasos.component';
import { FormularioPasoComponent } from '../formulario-paso/formulario-paso.component';

/**
 * Expediente de una sanción (pantalla de Farmacia): montos, desglose por clave, línea de tiempo de los 6 pasos con
 * quién movió cada uno, historial completo (con correcciones) y el formulario para registrar el siguiente paso o
 * corregir el actual. Lo que se registra aquí queda a nombre de Farmacia, aunque sea un paso de Recursos Materiales.
 */
@Component({
  selector: 'app-expediente-detalle',
  standalone: true,
  imports: [CommonModule, RouterLink, OficioWordComponent, DesgloseClavesComponent, LineaPasosComponent,
            FormularioPasoComponent],
  templateUrl: './expediente-detalle.component.html',
  styleUrl: './expediente-detalle.component.scss'
})
export class ExpedienteDetalleComponent implements OnChanges, OnDestroy {
  @Input({ required: true }) expedienteId!: number;
  @Output() cerrar = new EventEmitter<void>();
  @Output() actualizado = new EventEmitter<Expediente>();

  private readonly seguimiento = inject(SeguimientoService);
  private readonly cdr = inject(ChangeDetectorRef);
  private subs = new Subscription();

  readonly dinero = dinero;
  readonly montoCalculado = montoCalculado;
  readonly fechaTexto = fechaTexto;
  readonly etapaInfo = etapaInfo;
  readonly tiposOficio = TIPOS_OFICIO;

  expediente: Expediente | null = null;
  cargando = true;
  error: string | null = null;
  /** Formulario de avance (oculto hasta que se pide). */
  avanzando = false;
  /** Desglose por clave (plegado al entrar). */
  desgloseAbierto = false;
  /** Muestra el oficio en Word del pedido encima del expediente. */
  oficioAbierto = false;

  /** Para el formulario: registra el paso con la API de Farmacia. */
  readonly enviar = (avance: AvanceSancion) => this.seguimiento.avanzar(this.expedienteId, avance);

  ngOnChanges(): void {
    this.cargando = true;
    this.error = null;
    this.subs.add(this.seguimiento.getExpediente(this.expedienteId).subscribe({
      next: e => this.mostrar(e),
      error: (e: HttpErrorResponse) => {
        this.error = mensajeError(e, 'No se pudo abrir el expediente.');
        this.cargando = false;
        this.cdr.markForCheck();
      }
    }));
  }

  ngOnDestroy(): void {
    this.subs.unsubscribe();
  }

  guardado(e: Expediente): void {
    this.avanzando = false;
    this.mostrar(e);
    this.actualizado.emit(e);
  }

  private mostrar(e: Expediente): void {
    this.expediente = e;
    this.cargando = false;
    this.cdr.markForCheck();
  }
}
