import { Component, EventEmitter, Input, Output } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';

/**
 * Paginación de la guía de diseño:
 * «Mostrando 1–25 de 48 registros · Registros por página: 25»  [Anterior] 1 2 3 … 9 [Siguiente]
 * Páginas desde 1. El componente solo avisa; la pantalla cambia la página y vuelve a calcular.
 */
@Component({
  selector: 'app-paginacion',
  standalone: true,
  imports: [DecimalPipe, FormsModule],
  template: `
    <footer class="paginacion">
      <div class="paginacion-resumen">
        <span>Mostrando {{ primero | number }}–{{ ultimo | number }} de {{ total | number }} registros</span>
        <span aria-hidden="true">·</span>
        <label>
          Registros por página:
          <select [ngModel]="porPagina" (ngModelChange)="porPaginaChange.emit(+$event)">
            @for (opcion of opciones; track opcion) {
              <option [ngValue]="opcion">{{ opcion }}</option>
            }
          </select>
        </label>
      </div>

      <nav class="paginacion-controles" aria-label="Paginación">
        <button type="button" class="paginacion-boton" [disabled]="pagina <= 1" (click)="irA(pagina - 1)">Anterior</button>
        @for (boton of botones; track $index) {
          @if (boton === '…') {
            <span class="paginacion-salto">…</span>
          } @else {
            <button type="button" class="paginacion-boton" [class.activa]="boton === pagina"
                    [attr.aria-current]="boton === pagina ? 'page' : null" (click)="irA(boton)">{{ boton }}</button>
          }
        }
        <button type="button" class="paginacion-boton" [disabled]="pagina >= paginas" (click)="irA(pagina + 1)">Siguiente</button>
      </nav>
    </footer>
  `
})
export class PaginacionComponent {
  @Input() total = 0;
  @Input() pagina = 1;
  @Input() porPagina = 25;
  /** La guía pide 25 por página, con opción de 50 o 100. */
  @Input() opciones: readonly number[] = [25, 50, 100];
  @Output() paginaChange = new EventEmitter<number>();
  @Output() porPaginaChange = new EventEmitter<number>();

  get paginas(): number {
    return Math.max(1, Math.ceil(this.total / this.porPagina));
  }

  get primero(): number {
    return this.total === 0 ? 0 : (this.pagina - 1) * this.porPagina + 1;
  }

  get ultimo(): number {
    return Math.min(this.pagina * this.porPagina, this.total);
  }

  /** Hasta 7 páginas se muestran todas; con más: 1 … 4 5 6 … 12 */
  get botones(): (number | '…')[] {
    const total = this.paginas;
    if (total <= 7) return Array.from({ length: total }, (_, i) => i + 1);

    const cercanas = [this.pagina - 1, this.pagina, this.pagina + 1].filter(n => n > 1 && n < total);
    const botones: (number | '…')[] = [1];
    if (cercanas[0] > 2) botones.push('…');
    botones.push(...cercanas);
    if (cercanas[cercanas.length - 1] < total - 1) botones.push('…');
    botones.push(total);
    return botones;
  }

  irA(pagina: number): void {
    if (pagina >= 1 && pagina <= this.paginas && pagina !== this.pagina) this.paginaChange.emit(pagina);
  }
}
