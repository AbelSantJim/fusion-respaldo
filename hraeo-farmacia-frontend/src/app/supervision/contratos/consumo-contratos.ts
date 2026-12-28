import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { fechaCorta } from '../reportes/reporte';
import { Columna, Fila, TablaReporte } from '../reportes/tabla-reporte';
import {
  ArticuloConsumo, ContratosApi, mensajeError, moneda, PedidoArticulo, Periodo, ProveedorOpcion, pesos, porcentaje,
  ResumenContrato, ResumenPeriodo,
} from './contratos-api';

type Vista = 'PERIODO' | 'CONTRATO';
type Orden = '' | 'medicinas' | 'importeMaximo' | 'recibido' | 'consumido' | 'ultimaRecepcion';

const TIPOS = ['Contrato Abierto', 'Plurianual', 'Ampliacion Contrato', 'Contrato'];

const periodoTexto = (p: Periodo): string => `${p.tipo} ${p.folio ?? ''}${p.ejercicio ? ' · ' + p.ejercicio : ''}`;

// Consumo de contratos (módulo de SIGEPA): lo recibido de cada medicina contra el mínimo y el máximo. Por periodo, cada
// bolsa (Contrato Abierto, Plurianual, Ampliación) va por separado; por contrato, se suman todas sus bolsas (como el
// Excel de seguimiento). El consumo es solo lo recibido; lo en tránsito se muestra aparte y no cuenta.
@Component({
  selector: 'app-consumo-contratos',
  imports: [FormsModule, TablaReporte],
  styleUrls: ['../../almacen/recepcion-almacen/recepcion-comun.css', '../../almacen/despacho/despacho-comun.css', '../reportes/reportes.css', './contratos.css'],
  template: `
    <header class="screen-heading">
      <p class="eyebrow">Abasto · Consumo · Solo lectura</p>
      <h1>Consumo de contratos</h1>
      <p>Lo recibido de cada medicina contra el mínimo y el máximo del contrato. Cada año (contrato abierto, plurianual o
        ampliación) es un periodo separado.</p>
    </header>

    <section class="card">
      <div class="card-heading">
        <div>
          <p class="eyebrow">Solo medicinas (partida 25301)</p>
          <h2>{{ vista() === 'PERIODO' ? 'Periodos de contrato' : 'Contratos (todos los años)' }}</h2>
        </div>
        <div class="counters">
          <span>{{ filas().length }} {{ vista() === 'PERIODO' ? 'periodos' : 'contratos' }}</span>
          <span>Máximo {{ totalMaximo() }}</span>
          <span>Recibido {{ totalRecibido() }}</span>
        </div>
      </div>

      <nav class="pestanas" aria-label="Vista">
        <button type="button" [class.activa]="vista() === 'PERIODO'" (click)="cambiarVista('PERIODO')">Por periodo</button>
        <button type="button" [class.activa]="vista() === 'CONTRATO'" (click)="cambiarVista('CONTRATO')">Por contrato</button>
      </nav>

      <div class="report-filters">
        <input [(ngModel)]="busqueda" placeholder="Contrato, procedimiento, proveedor o medicina" (keyup.enter)="consultar()" />
        <select [(ngModel)]="ejercicio" aria-label="Ejercicio">
          <option value="">Todos los ejercicios</option>
          @for (e of ejercicios(); track e) { <option [value]="e">{{ e }}</option> }
        </select>
        @if (vista() === 'PERIODO') {
          <select [(ngModel)]="tipo" aria-label="Tipo">
            <option value="">Todos los tipos</option>
            @for (t of tipos; track t) { <option [value]="t">{{ t }}</option> }
          </select>
        }
        <select [(ngModel)]="proveedor" aria-label="Proveedor">
          <option value="">Todos los proveedores</option>
          @for (p of proveedores(); track p.clave) { <option [value]="p.clave">{{ p.nombre || p.clave }}</option> }
        </select>
        <label>Consumido desde <input type="number" min="0" max="100" step="5" [(ngModel)]="consumoDesde" /> %</label>
        <label>hasta <input type="number" min="0" max="100" step="5" [(ngModel)]="consumoHasta" /> %</label>
        <select [ngModel]="orden()" (ngModelChange)="orden.set($event)" aria-label="Ordenar por">
          <option value="">Orden: por ejercicio y contrato</option>
          <option value="medicinas">Orden: medicinas</option>
          <option value="importeMaximo">Orden: importe máximo</option>
          <option value="recibido">Orden: recibido</option>
          <option value="consumido">Orden: % consumido</option>
          <option value="ultimaRecepcion">Orden: última recepción</option>
        </select>
        <select [ngModel]="direccion()" (ngModelChange)="direccion.set($event)" aria-label="Dirección">
          <option value="desc">Mayor a menor</option>
          <option value="asc">Menor a mayor</option>
        </select>
        <button type="button" class="link-button" (click)="limpiar()">Limpiar</button>
        <button type="button" class="export-button" (click)="consultar()" [disabled]="cargando()">{{ cargando() ? 'Consultando…' : 'Consultar' }}</button>
      </div>
      <p class="hint">% consumido = importe recibido entre importe máximo. Lo en tránsito (pedido que aún no llega) no cuenta.
        El rango incluye el «desde» y excluye el «hasta» (con 100 entra también lo de 100 %).</p>
      @if (error()) { <div class="message error">{{ error() }}</div> }
      <app-tabla-reporte [id]="vista() === 'PERIODO' ? 'consumo-periodos' : 'consumo-contratos'"
        [titulo]="vista() === 'PERIODO' ? 'Consumo de contratos por periodo' : 'Consumo de contratos'"
        [columnas]="vista() === 'PERIODO' ? columnasPeriodo : columnasContrato" [filas]="filas()"
        [clicable]="true" [resaltar]="esElegido" (elegir)="abrir($event)"
        [vacio]="cargando() ? 'Consultando…' : 'No hay contratos con estos filtros.'" />
    </section>

    @if (titulo()) {
      <section class="card">
        <div class="card-heading">
          <div>
            <p class="eyebrow">Detalle del contrato</p>
            <h2>{{ titulo() }}</h2>
            <p class="hint">{{ subtitulo() }}</p>
          </div>
          <button type="button" class="link-button" (click)="cerrar()">Cerrar</button>
        </div>
        <div class="counters">
          <span>Mínimo {{ kpi().minimo }}</span>
          <span>Máximo {{ kpi().maximo }}</span>
          <span>Consumido (recibido) {{ kpi().recibido }} · {{ kpi().pct }}</span>
          <span>En tránsito (no cuenta) {{ kpi().transito }}</span>
          <span>Pedido (recibido + en tránsito) {{ kpi().pedido }}</span>
        </div>
        @if (errorDetalle()) { <div class="message error">{{ errorDetalle() }}</div> }
        <h3>Medicinas</h3>
        <p class="hint">Da clic en una medicina para ver los pedidos que la consumen.</p>
        <app-tabla-reporte id="consumo-articulos" [titulo]="'Medicinas de ' + titulo()" [columnas]="columnasArticulos"
          [filas]="filasArticulos()" [clicable]="true" [resaltar]="esArticulo" (elegir)="elegirArticulo($event)"
          [vacio]="cargandoDetalle() ? 'Cargando…' : 'El contrato no tiene medicinas.'" />
        @if (articulo()) {
          <h3>Pedidos de {{ articulo() }}</h3>
          <app-tabla-reporte id="consumo-pedidos" [titulo]="'Pedidos de ' + articulo()" [columnas]="columnasPedidos"
            [filas]="filasPedidos()" [vacio]="cargandoPedidos() ? 'Cargando…' : 'Ningún pedido consume esta medicina.'" />
        }
      </section>
    }
  `,
})
export class ConsumoContratos {
  private readonly api = inject(ContratosApi);
  readonly tipos = TIPOS;

  readonly vista = signal<Vista>('PERIODO');
  busqueda = '';
  ejercicio = '';
  tipo = '';
  proveedor = '';
  consumoDesde: number | null = null;
  consumoHasta: number | null = null;
  readonly orden = signal<Orden>('');
  readonly direccion = signal<'asc' | 'desc'>('desc');

  readonly ejercicios = signal<number[]>([]);
  readonly proveedores = signal<ProveedorOpcion[]>([]);
  readonly periodos = signal<ResumenPeriodo[]>([]);
  readonly contratos = signal<ResumenContrato[]>([]);
  readonly cargando = signal(false);
  readonly error = signal('');

  readonly periodoElegido = signal<ResumenPeriodo | null>(null);
  readonly contratoElegido = signal<ResumenContrato | null>(null);
  readonly articulos = signal<ArticuloConsumo[]>([]);
  readonly cargandoDetalle = signal(false);
  readonly errorDetalle = signal('');
  readonly articulo = signal<string | null>(null);
  readonly pedidos = signal<PedidoArticulo[]>([]);
  readonly cargandoPedidos = signal(false);

  readonly columnasPeriodo: Columna[] = [
    { id: 'contrato', titulo: 'Contrato' },
    { id: 'procedimiento', titulo: 'Procedimiento' },
    { id: 'periodo', titulo: 'Periodo' },
    { id: 'estatus', titulo: 'Estatus' },
    { id: 'proveedor', titulo: 'Proveedor' },
    { id: 'medicinas', titulo: 'Medicinas', numero: true },
    { id: 'importeMaximo', titulo: 'Importe máximo ($)', numero: true },
    { id: 'importeRecibido', titulo: 'Recibido ($)', numero: true },
    { id: 'importeEnTransito', titulo: 'En tránsito ($)', numero: true },
    { id: 'consumido', titulo: '% consumido' },
    { id: 'consumoTotal', titulo: '% con lo en tránsito' },
    { id: 'ultimaRecepcion', titulo: 'Última recepción' },
    { id: 'avisos', titulo: 'Avisos' },
  ];
  readonly columnasContrato: Columna[] = [
    { id: 'contrato', titulo: 'Contrato' },
    { id: 'procedimiento', titulo: 'Procedimiento' },
    { id: 'anio', titulo: 'Año(s)' },
    { id: 'bolsas', titulo: 'Bolsas' },
    { id: 'proveedor', titulo: 'Proveedor' },
    { id: 'medicinas', titulo: 'Medicinas', numero: true },
    { id: 'importeMaximo', titulo: 'Importe máximo ($)', numero: true },
    { id: 'importeRecibido', titulo: 'Recibido ($)', numero: true },
    { id: 'importeEnTransito', titulo: 'En tránsito ($)', numero: true },
    { id: 'consumido', titulo: '% consumido' },
    { id: 'consumoTotal', titulo: '% con lo en tránsito' },
    { id: 'ultimaRecepcion', titulo: 'Última recepción' },
  ];
  readonly columnasArticulos: Columna[] = [
    { id: 'articulo', titulo: 'Clave' },
    { id: 'descripcion', titulo: 'Descripción' },
    { id: 'cucop', titulo: 'CUCOP' },
    { id: 'unidad', titulo: 'Unidad' },
    { id: 'costo', titulo: 'Precio ($)' },
    { id: 'minimo', titulo: 'Mín', numero: true },
    { id: 'maximo', titulo: 'Máx', numero: true },
    { id: 'pedido', titulo: 'Pedido', numero: true },
    { id: 'recibido', titulo: 'Recibido', numero: true },
    { id: 'enTransito', titulo: 'En tránsito', numero: true },
    { id: 'disponible', titulo: 'Disponible', numero: true },
    { id: 'consumido', titulo: '% consumido' },
    { id: 'estado', titulo: 'Estado' },
    { id: 'importeRecibido', titulo: 'Importe recibido ($)', numero: true },
  ];
  readonly columnasPedidos: Columna[] = [
    { id: 'folio', titulo: 'Pedido' },
    { id: 'estatus', titulo: 'Estatus' },
    { id: 'emision', titulo: 'Emisión' },
    { id: 'requerida', titulo: 'Fecha requerida' },
    { id: 'orden', titulo: 'Orden de suministro' },
    { id: 'bolsa', titulo: 'Bolsa' },
    { id: 'pedido', titulo: 'Pedido', numero: true },
    { id: 'recibido', titulo: 'Recibido', numero: true },
    { id: 'enTransito', titulo: 'En tránsito', numero: true },
    { id: 'ultima', titulo: 'Última recepción' },
  ];

  /** Periodos o contratos en el orden elegido (el orden por omisión ya viene del servidor). */
  private readonly ordenados = computed<(ResumenPeriodo | ResumenContrato)[]>(() => {
    const lista: (ResumenPeriodo | ResumenContrato)[] = this.vista() === 'PERIODO' ? [...this.periodos()] : [...this.contratos()];
    const o = this.orden();
    if (!o) return lista;
    const valor = (r: ResumenPeriodo | ResumenContrato): number | string | null => {
      switch (o) {
        case 'medicinas': return r.medicinas;
        case 'importeMaximo': return r.importeMaximo;
        case 'recibido': return r.importeRecibido;
        case 'consumido': return r.porcentajeConsumido;
        case 'ultimaRecepcion': return r.ultimaRecepcion;
      }
    };
    const signo = this.direccion() === 'desc' ? -1 : 1;
    // Estable: en empate queda el orden por omisión; los vacíos van al final.
    return lista.map((r, i) => ({ r, i })).sort((a, b) => {
      const va = valor(a.r);
      const vb = valor(b.r);
      if (va === vb) return a.i - b.i;
      if (va === null) return 1;
      if (vb === null) return -1;
      return (va < vb ? -1 : 1) * signo;
    }).map((x) => x.r);
  });

  readonly filas = computed<Fila[]>(() => this.vista() === 'PERIODO'
    ? (this.ordenados() as ResumenPeriodo[]).map((p) => ({
      id: p.id,
      contrato: p.numeroContrato ?? 'Sin número',
      procedimiento: p.noProcedimiento,
      periodo: periodoTexto({ id: p.id, tipo: p.tipo, folio: p.folio, ejercicio: p.ejercicio }),
      estatus: p.estatus,
      proveedor: p.proveedorNombre ?? p.proveedor,
      medicinas: p.medicinas,
      importeMaximo: pesos(p.importeMaximo),
      importeRecibido: pesos(p.importeRecibido),
      importeEnTransito: pesos(p.importeEnTransito),
      consumido: porcentaje(p.porcentajeConsumido),
      consumoTotal: porcentaje(p.porcentajeConsumoTotal),
      ultimaRecepcion: fechaCorta(p.ultimaRecepcion),
      avisos: [p.medicinasBajoMinimo ? `${p.medicinasBajoMinimo} bajo el mínimo` : '',
        p.medicinasSinSaldo ? `${p.medicinasSinSaldo} sin saldo` : ''].filter((x) => x).join(' · '),
    }))
    : (this.ordenados() as ResumenContrato[]).map((c) => ({
      llave: `${c.numeroContrato}|${c.proveedor}`,
      contrato: c.numeroContrato,
      procedimiento: c.noProcedimiento,
      anio: c.ejercicios.join(', '),
      bolsas: c.periodos.map(periodoTexto).join(' + '),
      proveedor: c.proveedorNombre ?? c.proveedor,
      medicinas: c.medicinas,
      importeMaximo: pesos(c.importeMaximo),
      importeRecibido: pesos(c.importeRecibido),
      importeEnTransito: pesos(c.importeEnTransito),
      consumido: porcentaje(c.porcentajeConsumido),
      consumoTotal: porcentaje(c.porcentajeConsumoTotal),
      ultimaRecepcion: fechaCorta(c.ultimaRecepcion),
    })));

  readonly totalMaximo = computed(() => moneda(this.ordenados().reduce((s, r) => s + r.importeMaximo, 0)));
  readonly totalRecibido = computed(() => moneda(this.ordenados().reduce((s, r) => s + r.importeRecibido, 0)));

  readonly titulo = computed(() => this.periodoElegido()?.numeroContrato ?? this.contratoElegido()?.numeroContrato
    ?? (this.periodoElegido() ? 'Contrato sin número' : null));
  readonly subtitulo = computed(() => {
    const p = this.periodoElegido();
    if (p) return `${p.proveedorNombre ?? p.proveedor} · ${periodoTexto(p)} · ${p.noProcedimiento ?? 'Sin procedimiento'}`;
    const c = this.contratoElegido();
    return c ? `${c.proveedorNombre ?? c.proveedor} · ${c.periodos.map(periodoTexto).join(' + ')}` : '';
  });
  readonly kpi = computed(() => {
    const r = this.periodoElegido() ?? this.contratoElegido();
    return {
      minimo: moneda(r?.importeMinimo), maximo: moneda(r?.importeMaximo), recibido: moneda(r?.importeRecibido),
      transito: moneda(r?.importeEnTransito), pedido: moneda(r?.importePedido), pct: porcentaje(r?.porcentajeConsumido),
    };
  });
  readonly filasArticulos = computed<Fila[]>(() => this.articulos().map((a) => ({
    articulo: a.articulo, descripcion: a.descripcion, cucop: a.claveCucop, unidad: a.unidad,
    costo: a.costo.toLocaleString('es-MX', { minimumFractionDigits: 2, maximumFractionDigits: 2 }),
    minimo: a.minimo, maximo: a.maximo, pedido: a.pedido, recibido: a.recibido, enTransito: a.enTransito,
    disponible: a.disponible, consumido: porcentaje(a.porcentajeConsumido),
    estado: a.cumpleMinimo ? 'Cumple el mínimo' : 'Bajo el mínimo', importeRecibido: pesos(a.importeRecibido),
  })));
  readonly filasPedidos = computed<Fila[]>(() => this.pedidos().map((p) => ({
    folio: p.folio, estatus: p.estatus, emision: fechaCorta(p.fechaEmision), requerida: fechaCorta(p.fechaRequerida),
    orden: p.ordenSuministro, bolsa: periodoTexto(p.periodo), pedido: p.pedido, recibido: p.recibido,
    enTransito: p.enTransito, ultima: fechaCorta(p.ultimaRecepcion),
  })));

  readonly esElegido = (f: Fila): boolean => this.vista() === 'PERIODO'
    ? f['id'] === this.periodoElegido()?.id
    : f['llave'] === `${this.contratoElegido()?.numeroContrato}|${this.contratoElegido()?.proveedor}`;
  readonly esArticulo = (f: Fila): boolean => f['articulo'] === this.articulo();

  constructor() {
    // Liga del correo semanal: ?vista=contrato&ejercicio=2026&consumoHasta=40
    const q = inject(ActivatedRoute).snapshot.queryParamMap;
    if (q.get('vista')?.toUpperCase() === 'CONTRATO') this.vista.set('CONTRATO');
    this.ejercicio = q.get('ejercicio') ?? '';
    const desde = Number(q.get('consumoDesde')), hasta = Number(q.get('consumoHasta'));
    if (q.has('consumoDesde') && Number.isFinite(desde)) this.consumoDesde = desde;
    if (q.has('consumoHasta') && Number.isFinite(hasta)) this.consumoHasta = hasta;
    this.api.get<number[]>('consumo/ejercicios').subscribe({ next: (e) => this.ejercicios.set(e) });
    this.api.get<ProveedorOpcion[]>('consumo/proveedores').subscribe({ next: (p) => this.proveedores.set(p) });
    this.consultar();
  }

  cambiarVista(v: Vista): void {
    this.vista.set(v);
    this.cerrar();
    this.consultar();
  }

  limpiar(): void {
    this.busqueda = '';
    this.ejercicio = '';
    this.tipo = '';
    this.proveedor = '';
    this.consumoDesde = null;
    this.consumoHasta = null;
    this.orden.set('');
    this.consultar();
  }

  consultar(): void {
    const hasta = this.consumoHasta === 100 ? null : this.consumoHasta;
    const params = {
      busqueda: this.busqueda, ejercicio: this.ejercicio, proveedor: this.proveedor,
      consumoDesde: this.consumoDesde || null, consumoHasta: hasta,
      tipo: this.vista() === 'PERIODO' ? this.tipo : null,
    };
    this.cargando.set(true);
    this.error.set('');
    const fallo = (e: unknown) => { this.error.set(mensajeError(e, 'No se pudo consultar el consumo de contratos.')); this.cargando.set(false); };
    if (this.vista() === 'PERIODO') {
      this.api.get<ResumenPeriodo[]>('consumo/periodos', params).subscribe({
        next: (l) => { this.periodos.set(l); this.cargando.set(false); }, error: fallo,
      });
    } else {
      this.api.get<ResumenContrato[]>('consumo/contratos', params).subscribe({
        next: (l) => { this.contratos.set(l); this.cargando.set(false); }, error: fallo,
      });
    }
  }

  abrir(f: Fila): void {
    this.cerrar();
    this.cargandoDetalle.set(true);
    const listo = (l: ArticuloConsumo[]) => { this.articulos.set(l); this.cargandoDetalle.set(false); };
    const fallo = (e: unknown) => { this.errorDetalle.set(mensajeError(e, 'No se pudieron consultar las medicinas.')); this.cargandoDetalle.set(false); };
    if (this.vista() === 'PERIODO') {
      const p = this.periodos().find((x) => x.id === f['id']);
      if (!p) return;
      this.periodoElegido.set(p);
      this.api.get<ArticuloConsumo[]>(`consumo/periodos/${p.id}/articulos`).subscribe({ next: listo, error: fallo });
    } else {
      const c = this.contratos().find((x) => `${x.numeroContrato}|${x.proveedor}` === f['llave']);
      if (!c) return;
      this.contratoElegido.set(c);
      this.api.get<ArticuloConsumo[]>('consumo/contratos/articulos', { contrato: c.numeroContrato, proveedor: c.proveedor })
        .subscribe({ next: listo, error: fallo });
    }
  }

  elegirArticulo(f: Fila): void {
    const clave = String(f['articulo']);
    const ids = this.periodoElegido() ? [this.periodoElegido()!.id] : (this.contratoElegido()?.periodos ?? []).map((p) => p.id);
    this.articulo.set(clave);
    this.pedidos.set([]);
    this.cargandoPedidos.set(true);
    this.api.get<PedidoArticulo[]>('consumo/articulos/pedidos', { periodos: ids.join(','), articulo: clave }).subscribe({
      next: (l) => { this.pedidos.set(l); this.cargandoPedidos.set(false); },
      error: (e) => { this.errorDetalle.set(mensajeError(e, 'No se pudieron consultar los pedidos.')); this.cargandoPedidos.set(false); },
    });
  }

  cerrar(): void {
    this.periodoElegido.set(null);
    this.contratoElegido.set(null);
    this.articulos.set([]);
    this.articulo.set(null);
    this.pedidos.set([]);
    this.errorDetalle.set('');
  }
}
