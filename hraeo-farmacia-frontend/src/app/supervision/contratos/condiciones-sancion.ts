import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { CambioCondicion, CondicionSancion, ContratosApi, EdicionCondicion, mensajeError } from './contratos-api';

type Tipo = 'DIAS' | 'PENA';

// Condiciones de sanción de un contrato (días máximos y % de pena), con su historial. Si el contrato no tiene valor
// propio se usa el predeterminado. Supervisión los cambia aquí (en SIGEPA era con la clave de administrador); los
// puestos auxiliares solo los consultan.
@Component({
  selector: 'app-condiciones-sancion',
  imports: [FormsModule],
  styleUrls: ['../../almacen/recepcion-almacen/recepcion-comun.css', '../reportes/reportes.css', './contratos.css'],
  template: `
    <section class="condiciones">
      <h3>Condiciones de sanción</h3>
      <p class="hint">Se aplican a los pedidos atrasados de este contrato. Si no se han cambiado son
        {{ edicion()?.diasPredeterminados ?? 4 }} días y {{ pct(edicion()?.penaGeneral ?? 2.5) }} diario.</p>
      @if (error()) { <div class="message error">{{ error() }}</div> }
      @if (cargando()) { <p class="hint">Cargando…</p> }

      @for (c of visibles(); track c.empresa + c.proveedor) {
        <div class="condicion">
          @if (visibles().length > 1) { <p class="hint">{{ c.proveedorNombre || c.proveedor }}</p> }
          <div class="valores">
            <span class="valor">Días máximos de sanción <strong>{{ c.diasMaximos }} {{ c.diasMaximos === 1 ? 'día' : 'días' }}</strong>
              <span class="insignia" [class.propia]="!c.diasPredeterminado">{{ c.diasPredeterminado ? 'Predeterminado' : 'Del contrato' }}</span></span>
            <span class="valor">Pena convencional <strong>{{ pct(c.porcentajePena) }} diario</strong>
              <span class="insignia" [class.propia]="!c.penaPredeterminada">{{ c.penaPredeterminada ? 'Predeterminado' : 'Del contrato' }}</span></span>
            @if (edicion()?.disponible) {
              <button type="button" class="link-button" (click)="editar(c, 'DIAS')">Cambiar días</button>
              <button type="button" class="link-button" (click)="editar(c, 'PENA')">Cambiar % de pena</button>
            }
            <button type="button" class="link-button" (click)="alternarHistorial(c)">
              {{ historiales()[llave(c)] ? 'Ocultar historial' : 'Historial' }}</button>
          </div>
          @if (c.motivo) {
            <p class="hint">Último cambio: {{ c.motivo }} · {{ c.registradoPor }}, {{ fechaHora(c.registradoEn) }}</p>
          }
          @if (historiales()[llave(c)]; as h) {
            @if (h.length === 0) {
              <p class="hint">Sin cambios registrados: siempre ha usado los valores predeterminados.</p>
            } @else {
              <ul class="historial">
                @for (x of h; track $index) {
                  <li><strong>{{ x.diasMaximos }} días · {{ pct(x.porcentajePena) }}</strong> · {{ x.motivo }} ·
                    {{ x.registradoPor }}, {{ fechaHora(x.registradoEn) }}</li>
                }
              </ul>
            }
          }

          @if (cambio()?.llave === llave(c)) {
            <form class="cambio" (ngSubmit)="guardar(c)">
              <strong>{{ cambio()!.tipo === 'DIAS' ? 'Días máximos de sanción' : 'Porcentaje de pena convencional' }}</strong>
              <span class="hint">
                @if (cambio()!.tipo === 'DIAS') {
                  Días que se cobran como máximo por atraso; el día siguiente es el día de decisión.
                } @else {
                  Porcentaje diario sobre el valor de lo no entregado.
                }
                Predeterminado: {{ predeterminado() }}.</span>
              <label><input type="radio" name="propio" [(ngModel)]="propio" [value]="false" /> Predeterminado ({{ predeterminado() }})</label>
              <label><input type="radio" name="propio" [(ngModel)]="propio" [value]="true" /> Del contrato:
                <input type="number" name="valor" [(ngModel)]="valor" [disabled]="!propio"
                  [min]="cambio()!.tipo === 'DIAS' ? (edicion()?.diasMinimo ?? 1) : 0.01"
                  [max]="cambio()!.tipo === 'DIAS' ? (edicion()?.diasMaximo ?? 30) : 100"
                  [step]="cambio()!.tipo === 'DIAS' ? 1 : 0.01" />
                {{ cambio()!.tipo === 'DIAS' ? 'días' : '% diario' }}</label>
              <label>Motivo del cambio
                <input type="text" name="motivo" [(ngModel)]="motivo" maxlength="500"
                  placeholder="p. ej. cláusula de penas convencionales del contrato" /></label>
              <span class="hint">Se registra con tu usuario. Las sanciones de Proveedores se recalculan con el nuevo valor.</span>
              <div class="acciones">
                <button type="button" class="link-button" (click)="cambio.set(null)">Cancelar</button>
                <button type="submit" class="primary-button" [disabled]="guardando()">{{ guardando() ? 'Guardando…' : 'Guardar' }}</button>
              </div>
            </form>
          }
        </div>
      } @empty {
        @if (!cargando() && !error()) { <p class="hint">No se encontró el contrato en las bolsas vigentes o concluidas.</p> }
      }
      @if (guardado()) { <div class="message success">{{ guardado() }}</div> }
    </section>
  `,
})
export class CondicionesSancion {
  private readonly api = inject(ContratosApi);

  readonly contrato = input.required<string>();
  /** Clave del proveedor: si se indica, solo se muestra su contrato (el número puede repetirse entre proveedores). */
  readonly proveedor = input<string | null>(null);

  readonly condiciones = signal<CondicionSancion[]>([]);
  readonly edicion = signal<EdicionCondicion | null>(null);
  readonly cargando = signal(false);
  readonly error = signal('');
  readonly historiales = signal<Record<string, CondicionSancion[]>>({});
  readonly cambio = signal<{ llave: string; tipo: Tipo } | null>(null);
  readonly guardando = signal(false);
  readonly guardado = signal('');
  propio = false;
  valor: number | null = null;
  motivo = '';

  readonly visibles = computed(() => {
    const p = this.proveedor();
    return this.condiciones().filter((c) => !p || c.proveedor === p);
  });
  readonly predeterminado = computed(() => this.cambio()?.tipo === 'DIAS'
    ? `${this.edicion()?.diasPredeterminados ?? 4} días` : `${this.pct(this.edicion()?.penaGeneral ?? 2.5)} diario`);

  constructor() {
    this.api.get<EdicionCondicion>('condiciones-sancion/edicion').subscribe({ next: (e) => this.edicion.set(e) });
    effect(() => this.cargar(this.contrato()));
  }

  llave(c: CondicionSancion): string {
    return `${c.empresa}|${c.proveedor}`;
  }

  pct(v: number): string {
    return `${Number(v).toLocaleString('es-MX', { maximumFractionDigits: 2 })} %`;
  }

  fechaHora(v: string | null): string {
    return v ? new Date(v).toLocaleString('es-MX', { dateStyle: 'short', timeStyle: 'short' }) : '';
  }

  editar(c: CondicionSancion, tipo: Tipo): void {
    this.guardado.set('');
    this.error.set('');
    this.cambio.set({ llave: this.llave(c), tipo });
    this.propio = tipo === 'DIAS' ? !c.diasPredeterminado : !c.penaPredeterminada;
    this.valor = tipo === 'DIAS' ? c.diasMaximos : c.porcentajePena;
    this.motivo = '';
  }

  alternarHistorial(c: CondicionSancion): void {
    const k = this.llave(c);
    const actuales = { ...this.historiales() };
    if (actuales[k]) {
      delete actuales[k];
      this.historiales.set(actuales);
      return;
    }
    this.api.get<CondicionSancion[]>('condiciones-sancion/historial',
      { empresa: c.empresa, proveedor: c.proveedor, contrato: c.contrato }).subscribe({
      next: (h) => this.historiales.set({ ...this.historiales(), [k]: h }),
      error: (e) => this.error.set(mensajeError(e, 'No se pudo consultar el historial.')),
    });
  }

  guardar(c: CondicionSancion): void {
    const tipo = this.cambio()?.tipo;
    if (!tipo) return;
    if (this.propio && (this.valor === null || this.valor === undefined)) {
      this.error.set('Escribe el valor del contrato o elige el predeterminado.');
      return;
    }
    const nuevo = this.propio ? Number(this.valor) : null;
    // Se mandan los dos valores: el que no se cambia conserva el suyo (null = predeterminado).
    const cuerpo: CambioCondicion = {
      empresa: c.empresa, proveedor: c.proveedor, contrato: c.contrato, motivo: this.motivo,
      diasMaximos: tipo === 'DIAS' ? nuevo : c.diasPredeterminado ? null : c.diasMaximos,
      porcentajePena: tipo === 'PENA' ? nuevo : c.penaPredeterminada ? null : c.porcentajePena,
    };
    this.guardando.set(true);
    this.error.set('');
    this.api.put<CondicionSancion>('condiciones-sancion', cuerpo).subscribe({
      next: () => {
        this.guardando.set(false);
        this.cambio.set(null);
        this.guardado.set('Cambio guardado.');
        const k = this.llave(c);
        const h = { ...this.historiales() };
        delete h[k];
        this.historiales.set(h);
        this.cargar(this.contrato());
      },
      error: (e) => { this.guardando.set(false); this.error.set(mensajeError(e, 'No se pudo guardar el cambio.')); },
    });
  }

  private cargar(contrato: string): void {
    this.cargando.set(true);
    this.error.set('');
    this.api.get<CondicionSancion[]>('condiciones-sancion', { contrato }).subscribe({
      next: (l) => { this.condiciones.set(l); this.cargando.set(false); },
      error: (e) => { this.error.set(mensajeError(e, 'No se pudieron consultar las condiciones de sanción.')); this.cargando.set(false); },
    });
  }
}
