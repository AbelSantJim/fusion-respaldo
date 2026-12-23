import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Columna, Fila, TablaReporte } from '../reportes/tabla-reporte';
import { ContratoItem, ContratosApi, mensajeError, moneda, pesos, porcentaje } from './contratos-api';

/** Lo que no es medicina ni insumo de farmacia (claves 060, CUCOP 2540): SIGEPA tampoco lo muestra. */
export const esDeFarmacia = (c: ContratoItem): boolean =>
  !c.clave?.trim().startsWith('060') && !c.cucop?.trim().startsWith('2540');

// Partidas de contrato (módulo de SIGEPA): una fila por contrato, ejercicio y clave, con mínimo, máximo y consumo.
// El consumo es solo lo recibido (entradas concluidas); "Falta por pedir" = máximo − lo pedido.
@Component({
  selector: 'app-partidas-contrato',
  imports: [FormsModule, TablaReporte],
  styleUrls: ['../../almacen/recepcion-almacen/recepcion-comun.css', '../../almacen/despacho/despacho-comun.css', '../reportes/reportes.css'],
  template: `
    <header class="screen-heading">
      <p class="eyebrow">Abasto · Contratos · Solo lectura</p>
      <h1>Partidas de contrato</h1>
      <p>Partidas adjudicadas, sus cantidades y su consumo, del ejercicio anterior y el actual.</p>
    </header>

    <section class="card">
      <div class="card-heading">
        <div>
          <p class="eyebrow">Bolsas de Intelisis (Contrato Abierto, Plurianual, Ampliación)</p>
          <h2>Listado de partidas</h2>
        </div>
        <div class="counters">
          <span>{{ filas().length }} partidas</span>
          <span>{{ contratos() }} contratos</span>
          <span>Mínimos {{ importeMinimo() }}</span>
          <span>Máximos {{ importeMaximo() }}</span>
        </div>
      </div>

      <div class="report-filters">
        <input [ngModel]="buscar()" (ngModelChange)="buscar.set($event)"
          placeholder="Contrato, proveedor, procedimiento, clave o descripción" />
        <select [ngModel]="anioDesde()" (ngModelChange)="anioDesde.set($event)" aria-label="Año desde">
          <option value="">Desde: sin límite</option>
          @for (a of anios(); track a) { <option [value]="a">Desde {{ a }}</option> }
        </select>
        <select [ngModel]="anioHasta()" (ngModelChange)="anioHasta.set($event)" aria-label="Año hasta">
          <option value="">Hasta: sin límite</option>
          @for (a of anios(); track a) { <option [value]="a">Hasta {{ a }}</option> }
        </select>
        <select [ngModel]="proveedor()" (ngModelChange)="proveedor.set($event)" aria-label="Proveedor">
          <option value="">Todos los proveedores</option>
          @for (p of proveedores(); track p) { <option [value]="p">{{ p }}</option> }
        </select>
        <input [ngModel]="cucop()" (ngModelChange)="cucop.set($event)" placeholder="CUCOP" aria-label="CUCOP" />
        <button type="button" class="link-button" (click)="limpiar()">Limpiar</button>
        <button type="button" class="export-button" (click)="cargar()" [disabled]="cargando()">{{ cargando() ? 'Consultando…' : 'Actualizar' }}</button>
      </div>
      @if (error()) { <div class="message error">{{ error() }}</div> }
      <app-tabla-reporte id="partidas-contrato" titulo="Partidas de contrato" [columnas]="columnas" [filas]="filas()"
        [vacio]="cargando() ? 'Consultando partidas de contrato…' : 'No hay partidas con estos filtros.'" />
    </section>
  `,
})
export class PartidasContrato {
  private readonly api = inject(ContratosApi);

  readonly partidas = signal<ContratoItem[]>([]);
  readonly cargando = signal(false);
  readonly error = signal('');
  readonly buscar = signal('');
  readonly anioDesde = signal('');
  readonly anioHasta = signal('');
  readonly proveedor = signal('');
  readonly cucop = signal('');

  readonly columnas: Columna[] = [
    { id: 'numeroContrato', titulo: 'Número de contrato' },
    { id: 'clave', titulo: 'Clave' },
    { id: 'cucop', titulo: 'CUCOP' },
    { id: 'descripcion', titulo: 'Descripción' },
    { id: 'anio', titulo: 'Año' },
    { id: 'procedimiento', titulo: 'Procedimiento' },
    { id: 'min', titulo: 'Mínimo', numero: true },
    { id: 'max', titulo: 'Máximo', numero: true },
    { id: 'faltaPorPedir', titulo: 'Falta por pedir', numero: true },
    { id: 'recibido', titulo: 'Consumo', numero: true },
    { id: 'porcentaje', titulo: '% consumido' },
    { id: 'proveedor', titulo: 'Proveedor' },
    { id: 'precioUnitario', titulo: 'Precio unitario ($)' },
    { id: 'importeMinimo', titulo: 'Importe mínimo ($)', numero: true },
    { id: 'importeMaximo', titulo: 'Importe máximo ($)', numero: true },
  ];

  readonly anios = computed(() => [...new Set(this.partidas().map((p) => p.anioCompra).filter((a): a is string => !!a))]
    .sort((a, b) => b.localeCompare(a)));
  readonly proveedores = computed(() => [...new Set(this.partidas().map((p) => p.proveedor).filter((p): p is string => !!p))]
    .sort((a, b) => a.localeCompare(b, 'es')));

  readonly visibles = computed(() => {
    const t = this.buscar().trim().toLowerCase();
    const desde = this.anioDesde();
    const hasta = this.anioHasta();
    const prov = this.proveedor();
    const cucop = this.cucop().trim().toLowerCase();
    return this.partidas().filter((c) =>
      (!desde || (c.anioCompra ?? '') >= desde) && (!hasta || (c.anioCompra ?? '') <= hasta)
      && (!prov || c.proveedor === prov)
      && (!cucop || (c.cucop ?? '').toLowerCase().includes(cucop))
      && (!t || [c.numeroContrato, c.clave, c.cucop, c.descripcion, c.proveedor, c.numeroProcedimiento]
        .some((v) => (v ?? '').toLowerCase().includes(t))));
  });

  readonly filas = computed<Fila[]>(() => this.visibles().map((c) => ({
    numeroContrato: c.numeroContrato,
    clave: c.clave,
    cucop: c.cucop,
    descripcion: c.descripcion,
    anio: c.anioCompra,
    procedimiento: c.numeroProcedimiento,
    min: c.min,
    max: c.max,
    faltaPorPedir: Math.max(0, (Number(c.max) || 0) - (Number(c.pedido) || 0)),
    recibido: c.recibido,
    porcentaje: porcentaje(c.porcentajeConsumido),
    proveedor: c.proveedor,
    precioUnitario: c.precioUnitario === null ? null
      : c.precioUnitario.toLocaleString('es-MX', { minimumFractionDigits: 2, maximumFractionDigits: 4 }),
    importeMinimo: pesos(c.importeMinimo),
    importeMaximo: pesos(c.importeMaximo),
  })));

  readonly contratos = computed(() => new Set(this.visibles().map((c) => `${c.numeroContrato}|${c.proveedor}`)).size);
  readonly importeMinimo = computed(() => moneda(this.visibles().reduce((s, c) => s + (Number(c.importeMinimo) || 0), 0)));
  readonly importeMaximo = computed(() => moneda(this.visibles().reduce((s, c) => s + (Number(c.importeMaximo) || 0), 0)));

  constructor() {
    this.cargar();
  }

  cargar(): void {
    this.cargando.set(true);
    this.error.set('');
    this.api.get<ContratoItem[]>('partidas').subscribe({
      next: (l) => { this.partidas.set(l.filter(esDeFarmacia)); this.cargando.set(false); },
      error: (e) => { this.error.set(mensajeError(e, 'No se pudieron consultar las partidas de contrato.')); this.cargando.set(false); },
    });
  }

  limpiar(): void {
    this.buscar.set('');
    this.anioDesde.set('');
    this.anioHasta.set('');
    this.proveedor.set('');
    this.cucop.set('');
  }
}
