import { Component, Input } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Expediente } from '../seguimiento.models';
import { dinero, fechaTexto } from '../seguimiento-utilidades';

/** Cálculo de la plataforma desglosado por clave: lo que Farmacia envía a Recursos Materiales como sugerencia. */
@Component({
  selector: 'app-desglose-claves',
  standalone: true,
  imports: [CommonModule],
  template: `
    <div class="desglose">
      <div class="desglose-titulo">
        Cálculo de Farmacia por clave
        <span>al {{ fechaTexto(expediente.fechaCorte) }} · {{ expediente.diasAtraso }} {{ expediente.diasAtraso === 1 ? 'día' : 'días' }} de sanción</span>
      </div>
      <div *ngIf="!expediente.desgloseCongelado" class="aviso-seg">
        Este expediente es anterior al desglose guardado: las claves se calcularon hoy y pueden diferir del total del oficio.
      </div>
      <div class="table-responsive">
        <table class="table table-sm tabla-desglose">
          <thead>
            <tr>
              <th>Clave</th><th>Descripción</th><th class="text-end">Pedida</th><th class="text-end">Recibida</th>
              <th class="text-end">Pendiente al corte</th><th class="text-end">Costo unitario</th>
              <th class="text-end">Días</th><th class="text-end">Pena</th><th class="text-end">Deducción</th>
            </tr>
          </thead>
          <tbody>
            <tr *ngIf="!expediente.claves.length"><td colspan="9" class="text-center text-muted">Sin desglose disponible.</td></tr>
            <tr *ngFor="let c of expediente.claves">
              <td class="text-nowrap">{{ c.clave }}</td>
              <td>{{ c.descripcion || '—' }}</td>
              <td class="text-end">{{ c.cantidad | number: '1.0-2' }}</td>
              <td class="text-end">{{ c.recibida | number: '1.0-2' }}</td>
              <td class="text-end">{{ c.pendiente | number: '1.0-2' }}</td>
              <td class="text-end">{{ dinero(c.costo) }}</td>
              <td class="text-end">{{ c.diasPena }}</td>
              <td class="text-end">{{ dinero(c.pena) }}</td>
              <td class="text-end">{{ dinero(c.deduccion) }}</td>
            </tr>
          </tbody>
          <tfoot>
            <tr>
              <th colspan="7" class="text-end">Total del oficio</th>
              <th class="text-end">{{ dinero(expediente.penaCalculada) }}</th>
              <th class="text-end">{{ dinero(expediente.deduccionCalculada) }}</th>
            </tr>
          </tfoot>
        </table>
      </div>
    </div>`,
  styles: [`
    .desglose { margin: 0.75rem 0; }
    .desglose-titulo { font-weight: 600; margin-bottom: 0.4rem; }
    .desglose-titulo span { font-weight: 400; color: var(--g-secundario); margin-left: 0.4rem; font-size: 0.85rem; }
    .tabla-desglose { font-size: 0.85rem; margin-bottom: 0; }
    .tabla-desglose tfoot th { border-top: 2px solid var(--g-normal); }
  `]
})
export class DesgloseClavesComponent {
  @Input({ required: true }) expediente!: Expediente;
  readonly dinero = dinero;
  readonly fechaTexto = fechaTexto;
}
