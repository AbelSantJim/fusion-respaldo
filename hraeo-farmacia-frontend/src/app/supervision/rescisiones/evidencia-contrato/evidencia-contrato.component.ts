import { ChangeDetectorRef, Component, EventEmitter, Input, OnChanges, OnDestroy, Output, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { Subscription } from 'rxjs';
import { RescisionService } from '../rescision.service';
import { ContratoFaltas, EvidenciaContrato, OrdenFalta } from '../rescision.models';
import { AYUDA_FECHA_LIMITE, fechaTexto, mensajeError } from '../../seguimiento/seguimiento-utilidades';

/**
 * Modal con la evidencia de un contrato: las órdenes que llegaron tarde, las que nunca llegaron y sus sanciones. Cada
 * pedido y cada sanción tiene una liga que abre, en otra pestaña, ese pedido en Pedidos o su sanción en Seguimiento de
 * sanciones. Las sanciones pagadas se marcan en verde: su trámite concluyó.
 */
@Component({
  selector: 'app-evidencia-contrato',
  standalone: true,
  imports: [CommonModule, RouterLink],
  templateUrl: './evidencia-contrato.component.html',
  styleUrl: './evidencia-contrato.component.scss'
})
export class EvidenciaContratoComponent implements OnChanges, OnDestroy {
  @Input({ required: true }) contratoClave!: string;
  @Output() cerrar = new EventEmitter<void>();
  /** «Rescindir este contrato»: abre el inicio con el contrato ya elegido. */
  @Output() rescindir = new EventEmitter<ContratoFaltas>();
  /** «Ver la rescisión»: el contrato ya tiene una. */
  @Output() verRescision = new EventEmitter<number>();

  private readonly servicio = inject(RescisionService);
  private readonly cdr = inject(ChangeDetectorRef);
  private sub?: Subscription;

  readonly fechaTexto = fechaTexto;
  readonly ayudaFechaLimite = AYUDA_FECHA_LIMITE;

  evidencia: EvidenciaContrato | null = null;
  tarde: OrdenFalta[] = [];
  sinRecepcion: OrdenFalta[] = [];
  cargando = true;
  error: string | null = null;

  ngOnChanges(): void {
    this.sub?.unsubscribe();
    this.cargando = true;
    this.error = null;
    this.sub = this.servicio.getEvidencia(this.contratoClave).subscribe({
      next: e => {
        this.evidencia = e;
        this.tarde = e.ordenes.filter(o => o.tipo === 'TARDE');
        this.sinRecepcion = e.ordenes.filter(o => o.tipo === 'SIN_RECEPCION');
        this.cargando = false;
        this.cdr.markForCheck();
      },
      error: (e: HttpErrorResponse) => {
        this.error = mensajeError(e, 'No se pudo consultar la evidencia del contrato.');
        this.cargando = false;
        this.cdr.markForCheck();
      }
    });
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
  }

  /** «12 de 20» o la cantidad completa. */
  recibido(o: OrdenFalta): string {
    return `${o.recibido.toLocaleString('es-MX')} de ${o.cantidad.toLocaleString('es-MX')}`;
  }
}
