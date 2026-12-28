import { ChangeDetectorRef, Component, EventEmitter, Input, OnDestroy, OnInit, Output, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { Subscription } from 'rxjs';
import { RescisionService } from '../rescision.service';
import { ContratoFaltas, Rescision } from '../rescision.models';
import { mensajeError } from '../../seguimiento/seguimiento-utilidades';
import { firmaGuardada, guardarFirma } from '../rescision-utilidades';
import { Session } from '../../../auth/session';

/**
 * Botón «Rescindir contrato»: se escribe el número de contrato, se elige de la lista (un número puede tener varios
 * proveedores), se marca si está formalizado o no (el ERP no lo sabe) y, antes de iniciar, se pide confirmar la
 * advertencia: «¿Está seguro…? Esta acción tiene implicaciones legales». Se permite aunque tenga menos de 3 faltas.
 */
@Component({
  selector: 'app-iniciar-rescision',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './iniciar-rescision.component.html',
  styleUrl: './iniciar-rescision.component.scss'
})
export class IniciarRescisionComponent implements OnInit, OnDestroy {
  private readonly session = inject(Session);
  /** Contrato ya elegido (desde el modal de evidencia); null = escribir el número. */
  @Input() contrato: ContratoFaltas | null = null;
  @Output() cerrar = new EventEmitter<void>();
  @Output() iniciada = new EventEmitter<Rescision>();

  private readonly servicio = inject(RescisionService);
  private readonly cdr = inject(ChangeDetectorRef);
  private subs = new Subscription();

  numero = '';
  encontrados: ContratoFaltas[] | null = null;
  buscando = false;
  elegido: ContratoFaltas | null = null;
  /** Las dos casillas son excluyentes: null = sin marcar. */
  formalizado: boolean | null = null;
  firma = firmaGuardada(this.session, 'FARMACIA');
  motivo = '';
  /** Se muestra la advertencia antes de iniciar. */
  confirmando = false;
  guardando = false;
  error: string | null = null;

  ngOnInit(): void {
    if (this.contrato) {
      this.elegido = this.contrato;
      this.numero = this.contrato.contrato ?? '';
    }
  }

  ngOnDestroy(): void {
    this.subs.unsubscribe();
  }

  buscar(): void {
    if (!this.numero.trim()) return;
    this.buscando = true;
    this.error = null;
    this.elegido = null;
    this.subs.add(this.servicio.getContratos(this.numero, '', 0, 10).subscribe({
      next: p => {
        this.encontrados = p.contenido;
        // Un solo contrato sin rescisión: queda elegido
        if (p.contenido.length === 1 && !p.contenido[0].rescisionId) this.elegido = p.contenido[0];
        this.buscando = false;
        this.cdr.markForCheck();
      },
      error: (e: HttpErrorResponse) => {
        this.error = mensajeError(e, 'No se pudo buscar el contrato.');
        this.buscando = false;
        this.cdr.markForCheck();
      }
    }));
  }

  marcar(formalizado: boolean, marcado: boolean): void {
    this.formalizado = marcado ? formalizado : null;
  }

  get listo(): boolean {
    return !!this.elegido && this.formalizado !== null && !!this.firma.nombre.trim();
  }

  pedirConfirmacion(): void {
    if (!this.listo) {
      this.error = !this.elegido ? 'Busca y elige el contrato.'
        : this.formalizado === null ? 'Marca si el contrato está formalizado o no.' : 'Escribe tu nombre.';
      return;
    }
    this.error = null;
    this.confirmando = true;
  }

  iniciar(): void {
    if (!this.elegido || this.formalizado === null) return;
    this.guardando = true;
    this.error = null;
    this.subs.add(this.servicio.iniciar({
      contratoClave: this.elegido.contratoClave, formalizado: this.formalizado, fecha: null,
      nombre: this.firma.nombre, oficina: this.firma.oficina || null, motivo: this.motivo || null
    }).subscribe({
      next: r => {
        guardarFirma(this.session, 'FARMACIA', this.firma.nombre, this.firma.oficina);
        this.guardando = false;
        this.iniciada.emit(r);
      },
      error: (e: HttpErrorResponse) => {
        this.error = mensajeError(e, 'No se pudo iniciar la rescisión.');
        this.guardando = false;
        this.confirmando = false;
        this.cdr.markForCheck();
      }
    }));
  }
}
