import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { fechaCorta } from '../reportes/reporte';
import { Columna, Fila, TablaReporte } from '../reportes/tabla-reporte';
import { CondicionesSancion } from './condiciones-sancion';
import {
  BolsaContrato, ContratoItem, ContratosApi, mensajeError, moneda, PedidoDeContrato, pesos, porcentaje,
} from './contratos-api';
import { esDeFarmacia } from './partidas-contrato';

/** Un contrato: número + proveedor, con sus partidas de todos los ejercicios. */
interface ContratoResumen {
  numeroContrato: string; proveedor: string; proveedorClave: string | null; procedimiento: string; anios: string[];
  importeMinimo: number; importeMaximo: number; detalles: ContratoItem[];
}

// Contratos (módulo de SIGEPA): contratos resumidos (número + proveedor) y su detalle por ejercicio: bolsas, condiciones
// de sanción, partidas y pedidos. Las condiciones de sanción las cambia Supervisión.
@Component({
  selector: 'app-contratos-lista',
  imports: [FormsModule, TablaReporte, CondicionesSancion],
  styleUrls: ['../../almacen/recepcion-almacen/recepcion-comun.css', '../../almacen/despacho/despacho-comun.css', '../reportes/reportes.css', './contratos.css'],
  template: `
    <header class="screen-heading">
      <p class="eyebrow">Abasto · Contratos</p>
      <h1>Contratos</h1>
      <p>Contratos resumidos: da clic en uno para ver sus bolsas, condiciones de sanción, partidas y pedidos por ejercicio.</p>
    </header>

    <section class="card">
      <div class="card-heading">
        <div>
          <p class="eyebrow">Ejercicio anterior y actual</p>
          <h2>Listado de contratos</h2>
        </div>
        <div class="counters">
          <span>{{ visibles().length }} contratos</span>
          <span>Mínimos {{ importeMinimo() }}</span>
          <span>Máximos {{ importeMaximo() }}</span>
        </div>
      </div>

      <div class="report-filters">
        <input [ngModel]="buscar()" (ngModelChange)="buscar.set($event)"
          placeholder="Contrato, proveedor, procedimiento, clave o descripción" />
        <select [ngModel]="anio()" (ngModelChange)="anio.set($event)" aria-label="Ejercicio">
          <option value="">Todos los ejercicios</option>
          @for (a of anios(); track a) { <option [value]="a">{{ a }}</option> }
        </select>
        <select [ngModel]="proveedor()" (ngModelChange)="proveedor.set($event)" aria-label="Proveedor">
          <option value="">Todos los proveedores</option>
          @for (p of proveedores(); track p) { <option [value]="p">{{ p }}</option> }
        </select>
        <button type="button" class="link-button" (click)="buscar.set(''); anio.set(''); proveedor.set('')">Limpiar</button>
        <button type="button" class="export-button" (click)="cargar()" [disabled]="cargando()">{{ cargando() ? 'Consultando…' : 'Actualizar' }}</button>
      </div>
      @if (error()) { <div class="message error">{{ error() }}</div> }
      <app-tabla-reporte id="contratos" titulo="Contratos" [columnas]="columnas" [filas]="filas()"
        [clicable]="true" [resaltar]="esElegido" (elegir)="abrir($event)"
        [vacio]="cargando() ? 'Consultando contratos…' : 'No hay contratos con estos filtros.'" />
    </section>

    @if (elegido(); as c) {
      <section class="card">
        <div class="card-heading">
          <div>
            <p class="eyebrow">Detalle del contrato</p>
            <h2>{{ c.numeroContrato }}</h2>
            <p class="hint">{{ c.proveedor || 'Proveedor sin nombre' }} · {{ c.procedimiento || 'Sin procedimiento' }}</p>
          </div>
          <button type="button" class="link-button" (click)="elegido.set(null)">Cerrar</button>
        </div>

        <nav class="pestanas" aria-label="Ejercicio del contrato">
          <button type="button" [class.activa]="pestana() === 'GENERAL'" (click)="cambiarPestana('GENERAL')">General</button>
          @for (a of c.anios; track a) {
            <button type="button" [class.activa]="pestana() === a" (click)="cambiarPestana(a)">{{ a }}</button>
          }
        </nav>

        <h3>Bolsas del contrato</h3>
        @if (errorBolsas()) { <div class="message error">{{ errorBolsas() }}</div> }
        <app-tabla-reporte id="contrato-bolsas" [titulo]="'Bolsas de ' + c.numeroContrato" [columnas]="columnasBolsas"
          [filas]="filasBolsas()" [vacio]="cargandoBolsas() ? 'Cargando…' : 'No hay bolsas vigentes o concluidas.'" />
        @if (otros(); as o) {
          <p class="hint">Pedido y recibido incluyen {{ o.pedido }} pedido y {{ o.recibido }} recibido de material u otros
            almacenes (por ejemplo, material de curación). Esos pedidos no aparecen en «Pedidos del contrato».</p>
        }

        <app-condiciones-sancion [contrato]="c.numeroContrato" [proveedor]="c.proveedorClave" />

        <h3>Partidas {{ pestana() === 'GENERAL' ? 'de todos los ejercicios' : 'del ejercicio ' + pestana() }}</h3>
        <p class="hint">Importe mínimo {{ total('importeMinimo') }} · importe máximo {{ total('importeMaximo') }}.
          Consumo: solo lo recibido (entradas concluidas).</p>
        <app-tabla-reporte id="contrato-partidas" [titulo]="'Partidas de ' + c.numeroContrato" [columnas]="columnasPartidas"
          [filas]="filasPartidas()" vacio="No hay artículos registrados para este ejercicio." />

        <h3>Pedidos del contrato</h3>
        <p class="hint">Pedidos con algún renglón aplicado a una bolsa del contrato. Da clic en un pedido para ver sus medicinas.
          El importe no suma pedidos cancelados ni sin afectar.</p>
        @if (errorPedidos()) { <div class="message error">{{ errorPedidos() }}</div> }
        <app-tabla-reporte id="contrato-pedidos" [titulo]="'Pedidos de ' + c.numeroContrato" [columnas]="columnasPedidos"
          [filas]="filasPedidos()" [clicable]="true" [resaltar]="esPedido" (elegir)="elegirPedido($event)"
          [vacio]="cargandoPedidos() ? 'Consultando pedidos…' : 'No hay pedidos aplicados a este contrato.'" />
        @if (pedido(); as p) {
          <h3>Medicinas del pedido {{ p.folio }}</h3>
          <app-tabla-reporte id="contrato-pedido-medicinas" [titulo]="'Pedido ' + p.folio" [columnas]="columnasMedicinas"
            [filas]="filasMedicinas()" vacio="El pedido no tiene medicinas de este contrato." />
        }
      </section>
    }
  `,
})
export class ContratosLista {
  private readonly api = inject(ContratosApi);

  readonly contratosTodos = signal<ContratoResumen[]>([]);
  readonly cargando = signal(false);
  readonly error = signal('');
  readonly buscar = signal('');
  readonly anio = signal('');
  readonly proveedor = signal('');

  readonly elegido = signal<ContratoResumen | null>(null);
  readonly pestana = signal('GENERAL');
  readonly bolsas = signal<BolsaContrato[]>([]);
  readonly cargandoBolsas = signal(false);
  readonly errorBolsas = signal('');
  readonly pedidos = signal<PedidoDeContrato[]>([]);
  readonly cargandoPedidos = signal(false);
  readonly errorPedidos = signal('');
  readonly pedido = signal<PedidoDeContrato | null>(null);

  readonly columnas: Columna[] = [
    { id: 'numeroContrato', titulo: 'Número de contrato' },
    { id: 'anios', titulo: 'Ejercicio(s)' },
    { id: 'procedimiento', titulo: 'Procedimiento' },
    { id: 'proveedor', titulo: 'Proveedor' },
    { id: 'importeMinimo', titulo: 'Importe mínimo total ($)', numero: true },
    { id: 'importeMaximo', titulo: 'Importe máximo total ($)', numero: true },
  ];
  readonly columnasBolsas: Columna[] = [
    { id: 'movimiento', titulo: 'Movimiento' },
    { id: 'ejercicio', titulo: 'Ejercicio' },
    { id: 'estatus', titulo: 'Estatus' },
    { id: 'procedimiento', titulo: 'Procedimiento' },
    { id: 'emision', titulo: 'Emisión' },
    { id: 'vigente', titulo: 'Vigente hasta' },
    { id: 'medicinas', titulo: 'Medicinas', numero: true },
    { id: 'importeMinimo', titulo: 'Importe mínimo ($)', numero: true },
    { id: 'importeMaximo', titulo: 'Importe máximo ($)', numero: true },
    { id: 'importePedido', titulo: 'Pedido ($)', numero: true },
    { id: 'importeRecibido', titulo: 'Recibido ($)', numero: true },
    { id: 'porcentaje', titulo: '% recibido' },
  ];
  readonly columnasPartidas: Columna[] = [
    { id: 'anio', titulo: 'Ejercicio' },
    { id: 'clave', titulo: 'Artículo' },
    { id: 'cucop', titulo: 'CUCOP' },
    { id: 'descripcion', titulo: 'Descripción' },
    { id: 'min', titulo: 'Cantidad mínima', numero: true },
    { id: 'max', titulo: 'Cantidad máxima', numero: true },
    { id: 'faltaPorPedir', titulo: 'Falta por pedir', numero: true },
    { id: 'recibido', titulo: 'Consumo', numero: true },
    { id: 'porcentaje', titulo: '% consumido' },
    { id: 'precioUnitario', titulo: 'Precio unitario ($)' },
    { id: 'importeMinimo', titulo: 'Importe mínimo ($)', numero: true },
    { id: 'importeMaximo', titulo: 'Importe máximo ($)', numero: true },
  ];
  readonly columnasPedidos: Columna[] = [
    { id: 'folio', titulo: 'Folio' },
    { id: 'estatus', titulo: 'Estatus' },
    { id: 'emision', titulo: 'Emisión' },
    { id: 'requerida', titulo: 'Fecha requerida' },
    { id: 'limite', titulo: 'Fecha límite (Intelisis)' },
    { id: 'conclusion', titulo: 'Fecha de conclusión' },
    { id: 'importe', titulo: 'Importe ($)', numero: true },
    { id: 'procedimiento', titulo: 'Procedimiento' },
  ];
  readonly columnasMedicinas: Columna[] = [
    { id: 'clave', titulo: 'Clave' },
    { id: 'descripcion', titulo: 'Descripción' },
    { id: 'orden', titulo: 'Orden de suministro' },
    { id: 'bolsa', titulo: 'Bolsa' },
    { id: 'cantidad', titulo: 'Pedido', numero: true },
    { id: 'recibido', titulo: 'Recibido', numero: true },
    { id: 'pendiente', titulo: 'Pendiente', numero: true },
    { id: 'ultima', titulo: 'Última recepción' },
    { id: 'importe', titulo: 'Importe ($)', numero: true },
  ];

  readonly anios = computed(() => [...new Set(this.contratosTodos().flatMap((c) => c.anios))].sort((a, b) => b.localeCompare(a)));
  readonly proveedores = computed(() => [...new Set(this.contratosTodos().map((c) => c.proveedor).filter((p) => !!p))]
    .sort((a, b) => a.localeCompare(b, 'es')));

  readonly visibles = computed(() => {
    const t = this.buscar().trim().toLowerCase();
    const anio = this.anio();
    const prov = this.proveedor();
    return this.contratosTodos().filter((c) =>
      (!anio || c.anios.includes(anio)) && (!prov || c.proveedor === prov)
      && (!t || [c.numeroContrato, c.proveedor, c.procedimiento].some((v) => v.toLowerCase().includes(t))
        || c.detalles.some((d) => [d.clave, d.descripcion, d.cucop].some((v) => (v ?? '').toLowerCase().includes(t)))));
  });
  readonly filas = computed<Fila[]>(() => this.visibles().map((c) => ({
    numeroContrato: c.numeroContrato, anios: c.anios.join(', '), procedimiento: c.procedimiento, proveedor: c.proveedor,
    importeMinimo: pesos(c.importeMinimo), importeMaximo: pesos(c.importeMaximo),
  })));
  readonly importeMinimo = computed(() => moneda(this.visibles().reduce((s, c) => s + c.importeMinimo, 0)));
  readonly importeMaximo = computed(() => moneda(this.visibles().reduce((s, c) => s + c.importeMaximo, 0)));

  readonly detalles = computed(() => {
    const c = this.elegido();
    const p = this.pestana();
    return c ? c.detalles.filter((d) => p === 'GENERAL' || d.anioCompra === p) : [];
  });
  readonly filasPartidas = computed<Fila[]>(() => this.detalles().map((d) => ({
    anio: d.anioCompra, clave: d.clave, cucop: d.cucop, descripcion: d.descripcion, min: d.min, max: d.max,
    faltaPorPedir: Math.max(0, (Number(d.max) || 0) - (Number(d.pedido) || 0)), recibido: d.recibido,
    porcentaje: porcentaje(d.porcentajeConsumido),
    precioUnitario: d.precioUnitario === null ? null
      : d.precioUnitario.toLocaleString('es-MX', { minimumFractionDigits: 2, maximumFractionDigits: 4 }),
    importeMinimo: pesos(d.importeMinimo), importeMaximo: pesos(d.importeMaximo),
  })));
  readonly bolsasVisibles = computed(() => {
    const p = this.pestana();
    const clave = this.elegido()?.proveedorClave;
    return this.bolsas().filter((b) => (p === 'GENERAL' || String(b.ejercicio) === p) && (!clave || b.proveedorClave === clave));
  });
  /** Lo que suman las bolsas visibles por pedidos de otros almacenes o de material; null si no hay. */
  readonly otros = computed(() => {
    const b = this.bolsasVisibles();
    const pedido = b.reduce((s, x) => s + (x.importePedidoOtros || 0), 0);
    const recibido = b.reduce((s, x) => s + (x.importeRecibidoOtros || 0), 0);
    return pedido || recibido ? { pedido: moneda(pedido), recibido: moneda(recibido) } : null;
  });
  readonly filasBolsas = computed<Fila[]>(() => {
    return this.bolsasVisibles()
      .map((b) => ({
        movimiento: `${b.mov} ${b.folio ?? ''}`, ejercicio: b.ejercicio === null ? null : String(b.ejercicio),
        estatus: b.estatus, procedimiento: b.noProcedimiento, emision: fechaCorta(b.fechaEmision),
        vigente: fechaCorta(b.vigenteA), medicinas: b.medicinas, importeMinimo: pesos(b.importeMinimo),
        importeMaximo: pesos(b.importeMaximo), importePedido: pesos(b.importePedido),
        importeRecibido: pesos(b.importeRecibido),
        porcentaje: b.importeMaximo ? porcentaje(Math.round((b.importeRecibido / b.importeMaximo) * 1000) / 10) : '—',
      }));
  });
  readonly filasPedidos = computed<Fila[]>(() => this.pedidos().map((p) => ({
    id: p.id, folio: p.folio, estatus: p.estatus, emision: fechaCorta(p.fechaEmision), requerida: fechaCorta(p.fechaRequerida),
    limite: fechaCorta(p.fechaEntrega), conclusion: fechaCorta(p.fechaConclusion), importe: pesos(p.importe),
    procedimiento: p.noProcedimiento,
  })));
  readonly filasMedicinas = computed<Fila[]>(() => (this.pedido()?.medicinas ?? []).map((m) => ({
    clave: m.clave, descripcion: m.descripcion, orden: m.ordenSuministro, bolsa: m.bolsa, cantidad: m.cantidad,
    recibido: m.recibido, pendiente: Math.max(0, m.cantidad - m.recibido), ultima: fechaCorta(m.ultimaRecepcion),
    importe: pesos(m.cantidad * (m.costo ?? 0)),
  })));

  readonly esElegido = (f: Fila): boolean =>
    f['numeroContrato'] === this.elegido()?.numeroContrato && f['proveedor'] === this.elegido()?.proveedor;
  readonly esPedido = (f: Fila): boolean => f['id'] === this.pedido()?.id;

  constructor() {
    this.cargar();
  }

  cargar(): void {
    this.cargando.set(true);
    this.error.set('');
    this.api.get<ContratoItem[]>('partidas').subscribe({
      next: (l) => { this.contratosTodos.set(agrupar(l.filter(esDeFarmacia))); this.cargando.set(false); },
      error: (e) => { this.error.set(mensajeError(e, 'No se pudieron consultar los contratos.')); this.cargando.set(false); },
    });
  }

  abrir(f: Fila): void {
    const c = this.contratosTodos().find((x) => x.numeroContrato === f['numeroContrato'] && x.proveedor === f['proveedor']);
    if (!c) return;
    this.elegido.set(c);
    this.pestana.set('GENERAL');
    this.bolsas.set([]);
    this.errorBolsas.set('');
    this.cargandoBolsas.set(true);
    this.api.get<BolsaContrato[]>('bolsas', { contrato: c.numeroContrato }).subscribe({
      next: (b) => { this.bolsas.set(b); this.cargandoBolsas.set(false); },
      error: (e) => { this.errorBolsas.set(mensajeError(e, 'No se pudieron consultar las bolsas.')); this.cargandoBolsas.set(false); },
    });
    this.cargarPedidos();
  }

  cambiarPestana(p: string): void {
    this.pestana.set(p);
    this.cargarPedidos();
  }

  elegirPedido(f: Fila): void {
    this.pedido.set(this.pedidos().find((p) => p.id === f['id']) ?? null);
  }

  total(campo: 'importeMinimo' | 'importeMaximo'): string {
    return moneda(this.detalles().reduce((s, d) => s + (Number(d[campo]) || 0), 0));
  }

  private cargarPedidos(): void {
    const c = this.elegido();
    if (!c) return;
    const p = this.pestana();
    this.pedidos.set([]);
    this.pedido.set(null);
    this.errorPedidos.set('');
    this.cargandoPedidos.set(true);
    this.api.get<PedidoDeContrato[]>('pedidos', { contrato: c.numeroContrato, ejercicio: p === 'GENERAL' ? null : p }).subscribe({
      next: (l) => { this.pedidos.set(l); this.cargandoPedidos.set(false); },
      error: (e) => { this.errorPedidos.set(mensajeError(e, 'No se pudieron consultar los pedidos.')); this.cargandoPedidos.set(false); },
    });
  }
}

/** Agrupa las partidas por número de contrato y proveedor (igual que Contratos de SIGEPA). */
function agrupar(detalles: ContratoItem[]): ContratoResumen[] {
  const grupos = new Map<string, ContratoResumen>();
  for (const d of detalles) {
    const numero = d.numeroContrato?.trim();
    if (!numero) continue;
    const proveedor = d.proveedor ?? '';
    const llave = `${numero}\u0000${proveedor}`;
    let c = grupos.get(llave);
    if (!c) {
      c = { numeroContrato: numero, proveedor, proveedorClave: d.proveedorClave, procedimiento: d.numeroProcedimiento ?? '',
        anios: [], importeMinimo: 0, importeMaximo: 0, detalles: [] };
      grupos.set(llave, c);
    }
    if (d.anioCompra && !c.anios.includes(d.anioCompra)) c.anios.push(d.anioCompra);
    c.importeMinimo += Number(d.importeMinimo) || 0;
    c.importeMaximo += Number(d.importeMaximo) || 0;
    c.detalles.push(d);
  }
  return [...grupos.values()].map((c) => ({ ...c, anios: c.anios.sort((a, b) => b.localeCompare(a)) }));
}
