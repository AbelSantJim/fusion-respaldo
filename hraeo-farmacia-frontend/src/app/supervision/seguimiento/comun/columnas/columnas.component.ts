import { Component, Input } from '@angular/core';
import { CommonModule } from '@angular/common';
import { SeleccionColumnas } from './columnas';

/**
 * Botón "Columnas" y su modal: casillas con las columnas que se ven en la tabla y salen en Excel y PDF (lo mismo para
 * los dos). La elección se aplica al pulsar Aceptar (Cancelar la descarta).
 */
@Component({
  selector: 'app-columnas',
  standalone: true,
  imports: [CommonModule],
  template: `
    <button type="button" class="btn-toolbar" (click)="abrir()" title="Elegir qué columnas se ven en la tabla y salen en Excel y PDF">
            <span>Columnas</span>
    </button>

    <div *ngIf="borrador" class="modal-overlay" (click)="cancelar()">
      <div class="modal-dialog" role="dialog" aria-modal="true" aria-labelledby="columnas-titulo"
           (click)="$event.stopPropagation()">
        <div class="modal-header">
          <h4 id="columnas-titulo">Columnas</h4>
          <button type="button" class="close-btn" (click)="cancelar()" aria-label="Cerrar">&times;</button>
        </div>
        <div class="modal-body">
          <p class="text-muted small mb-3">
            Marca las columnas que quieres ver en la tabla. El Excel y el PDF salen con las mismas.
          </p>
          <div class="column-checkboxes-grid">
            <label *ngFor="let c of seleccion.columnas" class="col-check-item">
              <input type="checkbox" [checked]="borrador.has(c.clave)" (change)="alternar(c.clave)" />
              <span>{{ c.etiqueta }}<span *ngIf="c.soloArchivo" class="text-muted small"> (solo en Excel/PDF)</span></span>
            </label>
          </div>
          <p *ngIf="borrador.size === 0" class="text-danger small mt-3 mb-0">Marca al menos una columna.</p>
        </div>
        <div class="modal-footer">
          <button type="button" class="btn-toolbar" (click)="todas()">Mostrar todas</button>
          <button type="button" class="btn-toolbar ms-auto" (click)="cancelar()">Cancelar</button>
          <button type="button" class="btn-primary-wine" [disabled]="borrador.size === 0" (click)="aceptar()">Aceptar</button>
        </div>
      </div>
    </div>
  `
})
export class ColumnasComponent {
  @Input({ required: true }) seleccion!: SeleccionColumnas<any>;

  /** Casillas mientras el modal está abierto; null = cerrado. */
  borrador: Set<string> | null = null;

  abrir(): void {
    this.borrador = new Set(this.seleccion.elegidasEnOrden.map(c => c.clave));
  }

  alternar(clave: string): void {
    if (!this.borrador) return;
    if (this.borrador.has(clave)) this.borrador.delete(clave);
    else this.borrador.add(clave);
  }

  todas(): void {
    this.borrador = new Set(this.seleccion.columnas.map(c => c.clave));
  }

  aceptar(): void {
    if (this.borrador?.size) this.seleccion.guardar(this.borrador);
    this.borrador = null;
  }

  cancelar(): void {
    this.borrador = null;
  }
}
