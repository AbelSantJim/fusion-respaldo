import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Columna, Fila, TablaReporte } from '../reportes/tabla-reporte';
import { PedidoDetalle } from './pedido-detalle';
import { EntregasMes, PedidoItem, PedidosApi, ProveedorOpcion, SEMAFOROS, Semaforo } from './pedidos-api';
import {
  NOMBRE_SEMAFORO, dinero, etiquetaPlazoSancion, fechaTexto, nombreMes, nombreProveedor, semaforo, textoSemaforo,
  totalSancion,
} from './pedidos-utilidades';
import { SancionesPedido } from './sanciones-pedido';

interface Filtros {
  busqueda: string; proveedor: string; estatus: string; proyecto: string; contrato: string; ejercicio: string;
  clave: string; desde: string; hasta: string;
}
const SIN_FILTROS: Filtros = { busqueda: '', proveedor: '', estatus: '', proyecto: '', contrato: '', ejercicio: '', clave: '', desde: '', hasta: '' };

const pesos = (v: number | null | undefined): number | null => (v === null || v === undefined ? null : Math.round(v * 100) / 100);

function mesActual(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

function moverMes(mes: string, n: number): string {
  const [anio, m] = mes.split('-').map(Number);
  const d = new Date(anio, m - 1 + n, 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

// Pedidos a proveedor de medicinas (módulo de SIGEPA integrado a SICOMED): semáforo de entrega, filtros, entregas por
// mes, detalle con lotes y sanciones. Todo sale de las copias de Intelisis; es solo consulta.
@Component({
  selector: 'app-pedidos-supervision',
  imports: [FormsModule, RouterLink, TablaReporte, PedidoDetalle, SancionesPedido],
  styleUrls: ['../../almacen/recepcion-almacen/recepcion-comun.css', '../../almacen/despacho/despacho-comun.css', '../reportes/reportes.css', './pedidos.css'],
  template: `
    <header class="screen-heading">
      <p class="eyebrow">Abasto · Solo lectura</p>
      <h1>Pedidos</h1>
      <p>Pedidos a proveedor de medicinas registrados en Intelisis y sus fechas de entrega comprometidas. Da clic en un pedido
        para ver sus medicinas, lotes y sanciones. Los pedidos propios se capturan en la plataforma.</p>
      <p><a class="link-button" routerLink="/contabilidad/pedidos/nuevo">Nuevo pedido</a></p>
    </header>

    <section class="card">
      <div class="card-heading">
        <div>
          <p class="eyebrow">Filtros</p>
          <h2>Buscar pedidos</h2>
        </div>
      </div>
      <form class="report-filters" (ngSubmit)="consultar()">
        <input name="busqueda" [(ngModel)]="filtros.busqueda" placeholder="Folio, proveedor, contrato, procedimiento u orden de suministro" />
        <select name="proveedor" [(ngModel)]="filtros.proveedor">
          <option value="">Todos los proveedores</option>
          @for (p of proveedores(); track p.clave) { <option [value]="p.clave">{{ p.nombre || p.clave }}</option> }
        </select>
        <select name="estatus" [(ngModel)]="filtros.estatus">
          <option value="">Todos los estatus</option>
          <option value="PENDIENTE">Pendiente</option>
          <option value="CONCLUIDO">Concluido</option>
          <option value="CANCELADO">Cancelado</option>
          <option value="SINAFECTAR">Sin afectar</option>
        </select>
      </form>
      <form class="report-filters" (ngSubmit)="consultar()">
        <input name="contrato" [(ngModel)]="filtros.contrato" placeholder="Contrato (número exacto)" />
        <input name="ejercicio" [(ngModel)]="filtros.ejercicio" placeholder="Ejercicio (con contrato)" class="corto" [disabled]="!filtros.contrato" />
        <input name="clave" [(ngModel)]="filtros.clave" placeholder="Clave de medicina" />
        <input name="proyecto" [(ngModel)]="filtros.proyecto" placeholder="Proyecto" class="corto" />
        <label>Límite desde <input type="date" name="desde" [(ngModel)]="filtros.desde" /></label>
        <label>hasta <input type="date" name="hasta" [(ngModel)]="filtros.hasta" /></label>
        <button type="button" class="link-button" (click)="limpiar()">Limpiar</button>
        <button type="submit" class="export-button" [disabled]="cargando()">{{ cargando() ? 'Consultando…' : 'Consultar' }}</button>
      </form>
      @if (errorFiltros()) { <div class="message error">{{ errorFiltros() }}</div> }

      <div class="semaforos">
        @for (s of semaforosLista; track s) {
          <button type="button" class="chip-semaforo" [class]="'chip-semaforo ' + s" [class.activo]="semaforos().has(s)" (click)="alternarSemaforo(s)">
            <span class="punto"></span> {{ nombreSemaforo[s] }} <strong>{{ conteo()[s] ?? 0 }}</strong>
          </button>
        }
        <label class="parcial-filtro">
          <input type="checkbox" [ngModel]="parcial()" (ngModelChange)="parcial.set($event); cargar()" />
          Solo pedidos con entrega parcial <strong>{{ conteo()['parcial'] ?? 0 }}</strong>
        </label>
      </div>
      <p class="hint">Fecha límite = la de entrega de Intelisis. Los pedidos sin afectar (SINAFECTAR) salen en gris: no cuentan en
        Almacén ni en Trazabilidad.</p>
    </section>

    <div class="vistas">
      <button type="button" [class.activa]="vista() === 'listado'" (click)="vista.set('listado')">Listado</button>
      <button type="button" [class.activa]="vista() === 'calendario'" (click)="verCalendario()">Entregas por mes</button>
    </div>

    @if (vista() === 'listado') {
      <section class="card">
        <div class="card-heading">
          <div>
            <p class="eyebrow">Pedidos de Intelisis</p>
            <h2>Listado de pedidos</h2>
          </div>
          <div class="counters">
            <span>{{ pedidos().length.toLocaleString('es-MX') }} pedidos</span>
            <span>{{ importeTotal() }}</span>
            <span class="danger">{{ conSancion() }} con sanción</span>
          </div>
        </div>
        <div class="report-filters">
          <label>Ordenar por
            <select [ngModel]="orden()" (ngModelChange)="orden.set($event); cargar()">
              <option value="fechaEntrega">Fecha límite</option>
              <option value="fechaRequerida">Fecha requerida</option>
              <option value="fechaRealEntrega">Fecha real de entrega</option>
              <option value="importe">Importe</option>
              <option value="proveedor">Proveedor</option>
            </select>
          </label>
          <select class="corto" [ngModel]="direccion()" (ngModelChange)="direccion.set($event); cargar()">
            <option value="asc">Ascendente</option>
            <option value="desc">Descendente</option>
          </select>
        </div>
        @if (error()) { <div class="message error">{{ error() }}</div> }
        <app-tabla-reporte id="pedidos" titulo="Pedidos a proveedor" [periodo]="periodo()" [columnas]="columnas" [filas]="filas()"
          [clicable]="true" [resaltar]="esElegido" [claseFila]="claseFila" (elegir)="abrir($event)" (elegirCelda)="celda($event)"
          [vacio]="cargando() ? 'Consultando pedidos…' : 'No hay pedidos que coincidan con la búsqueda.'" />
      </section>
    } @else {
      <section class="card">
        <div class="card-heading">
          <div>
            <p class="eyebrow">Por mes de la fecha límite</p>
            <h2>Entregas por mes</h2>
          </div>
          <div class="counters">
            <span>{{ totalCalendario().toLocaleString('es-MX') }} pedidos</span>
            <span>{{ importeCalendario() }}</span>
          </div>
        </div>
        <div class="report-filters">
          <button type="button" class="link-button" (click)="moverCalendario(-meses())">◂ Anterior</button>
          <label>Desde <input type="month" [ngModel]="mesInicio()" (ngModelChange)="mesInicio.set($event || mesActual()); cargarCalendario()" /></label>
          <select class="corto" [ngModel]="meses()" (ngModelChange)="meses.set(+$event); cargarCalendario()">
            <option [value]="1">1 mes</option>
            <option [value]="3">3 meses</option>
            <option [value]="6">6 meses</option>
            <option [value]="12">12 meses</option>
          </select>
          <button type="button" class="link-button" (click)="moverCalendario(meses())">Siguiente ▸</button>
        </div>
        @if (cargandoCalendario()) { <p class="hint">Consultando entregas…</p> }
        @if (errorCalendario()) { <div class="message error">{{ errorCalendario() }}</div> }
        <div class="meses">
          @for (m of entregas(); track m.anio * 100 + m.mes) {
            <article class="mes" [class.vacio]="!m.totalPedidos">
              <button type="button" class="mes-encabezado" [disabled]="!m.totalPedidos" (click)="alternarMes(m)">
                <span class="mes-nombre">{{ mesAbierto(m) ? '▾' : '▸' }} {{ nombreMes(m.anio, m.mes) }}</span>
                <span class="mes-resumen">
                  @for (s of semaforosLista; track s) {
                    @if (cuenta(m, s)) { <span class="punto-cuenta" [class]="'punto-cuenta ' + s"><span class="punto"></span>{{ cuenta(m, s) }}</span> }
                  }
                  <span>{{ m.totalPedidos }} pedidos</span>
                  <strong>{{ dinero(m.importeTotal) }}</strong>
                </span>
              </button>
              @if (mesAbierto(m)) {
                <app-tabla-reporte [id]="'pedidos-mes'" [titulo]="'Entregas de ' + nombreMes(m.anio, m.mes)" [columnas]="columnasMes"
                  [filas]="filasMes(m)" [clicable]="true" [claseFila]="claseFila" (elegir)="abrir($event)" />
              }
            </article>
          }
        </div>
      </section>
    }

    @if (elegido(); as p) {
      <app-pedido-detalle [pedido]="p" (cerrar)="elegido.set(null)" (verSanciones)="verSanciones($event)" />
    }
    @if (sancionesDe(); as p) {
      <app-sanciones-pedido [pedidoId]="p.id" [folio]="p.folio" (cerrar)="sancionesDe.set(null)" />
    }
  `,
})
export class PedidosSupervision {
  private readonly api = inject(PedidosApi);

  readonly semaforosLista = SEMAFOROS;
  readonly nombreSemaforo = NOMBRE_SEMAFORO;
  readonly dinero = dinero;
  readonly nombreMes = nombreMes;
  readonly mesActual = mesActual;

  filtros: Filtros = { ...SIN_FILTROS };
  /** Filtros con los que se consultó por última vez (los del formulario solo cuentan al pulsar Consultar). */
  private aplicado: Filtros = { ...SIN_FILTROS };
  readonly semaforos = signal<Set<Semaforo>>(new Set());
  readonly parcial = signal(false);
  readonly orden = signal('fechaEntrega');
  readonly direccion = signal('asc');
  readonly vista = signal<'listado' | 'calendario'>('listado');

  readonly proveedores = signal<ProveedorOpcion[]>([]);
  readonly conteo = signal<Partial<Record<string, number>>>({});
  readonly pedidos = signal<PedidoItem[]>([]);
  readonly cargando = signal(false);
  readonly error = signal('');
  readonly errorFiltros = signal('');

  readonly mesInicio = signal(mesActual());
  readonly meses = signal(3);
  readonly entregas = signal<EntregasMes[]>([]);
  readonly cargandoCalendario = signal(false);
  readonly errorCalendario = signal('');
  readonly mesesAbiertos = signal<Set<number>>(new Set());

  readonly elegido = signal<PedidoItem | null>(null);
  readonly sancionesDe = signal<PedidoItem | null>(null);

  readonly columnas: Columna[] = [
    { id: 'folio', titulo: 'Folio' },
    { id: 'proveedor', titulo: 'Proveedor' },
    { id: 'proveedorClave', titulo: 'Clave proveedor' },
    { id: 'contrato', titulo: 'Contrato' },
    { id: 'procedimiento', titulo: 'Procedimiento' },
    { id: 'fechaRequerida', titulo: 'Fecha requerida' },
    { id: 'fechaEntrega', titulo: 'Fecha límite' },
    { id: 'fechaRealEntrega', titulo: 'Fecha real' },
    { id: 'tipoLicitacion', titulo: 'Tipo licitación' },
    { id: 'proyecto', titulo: 'Proyecto' },
    { id: 'importe', titulo: 'Importe ($)', numero: true },
    { id: 'estatus', titulo: 'Estatus' },
    { id: 'estado', titulo: 'Entrega' },
    { id: 'sancion', titulo: 'Sanción ($)', numero: true, clic: true },
    { id: 'diasAtraso', titulo: 'Días de atraso' },
    { id: 'plazo', titulo: 'Plazo de la sanción' },
  ];
  readonly columnasMes: Columna[] = [
    { id: 'fechaEntrega', titulo: 'Fecha límite' },
    { id: 'folio', titulo: 'Folio' },
    { id: 'proveedor', titulo: 'Proveedor' },
    { id: 'contrato', titulo: 'Contrato' },
    { id: 'estado', titulo: 'Entrega' },
    { id: 'importe', titulo: 'Importe ($)', numero: true },
  ];

  readonly filas = computed<Fila[]>(() => this.pedidos().map((p) => this.fila(p)));
  readonly importeTotal = computed(() => dinero(this.pedidos().reduce((s, p) => s + (p.importe ?? 0), 0)));
  readonly conSancion = computed(() => this.pedidos().filter((p) => p.sancion).length.toLocaleString('es-MX'));
  readonly totalCalendario = computed(() => this.entregas().reduce((s, m) => s + m.totalPedidos, 0));
  readonly importeCalendario = computed(() => dinero(this.entregas().reduce((s, m) => s + m.importeTotal, 0)));
  /** Rango de fechas consultado, para el encabezado de los archivos (aplicado no es señal: se lee al dibujar). */
  periodo(): string {
    const a = this.aplicado;
    return a.desde || a.hasta ? `Fecha límite ${fechaTexto(a.desde) || '…'} a ${fechaTexto(a.hasta) || '…'}` : '';
  }

  readonly esElegido = (f: Fila): boolean => f['id'] === this.elegido()?.id;
  readonly claseFila = (f: Fila): string => `semaforo-${f['semaforo']}`;

  constructor() {
    // Ligas desde otras pantallas: ?contrato=…&ejercicio=…&clave=…&proveedor=…
    const q = inject(ActivatedRoute).snapshot.queryParamMap;
    for (const k of ['contrato', 'ejercicio', 'clave', 'proveedor', 'busqueda'] as const) {
      const v = q.get(k);
      if (v) this.filtros[k] = v;
    }
    this.aplicado = { ...this.filtros };
    this.api.get<ProveedorOpcion[]>('proveedores').subscribe({ next: (l) => this.proveedores.set(l), error: () => this.proveedores.set([]) });
    this.cargar();
  }

  consultar(): void {
    if (this.filtros.desde && this.filtros.hasta && this.filtros.desde > this.filtros.hasta) {
      this.errorFiltros.set('La fecha "desde" no puede ser posterior a "hasta".');
      return;
    }
    if (this.filtros.ejercicio && !/^\d{4}$/.test(this.filtros.ejercicio.trim())) {
      this.errorFiltros.set('El ejercicio es un año de cuatro dígitos.');
      return;
    }
    this.errorFiltros.set('');
    if (!this.filtros.contrato) this.filtros.ejercicio = '';
    this.aplicado = { ...this.filtros };
    this.elegido.set(null);
    this.sancionesDe.set(null);
    this.cargar();
    if (this.vista() === 'calendario') this.cargarCalendario();
  }

  limpiar(): void {
    this.filtros = { ...SIN_FILTROS };
    this.semaforos.set(new Set());
    this.parcial.set(false);
    this.consultar();
  }

  alternarSemaforo(s: Semaforo): void {
    const nuevos = new Set(this.semaforos());
    if (nuevos.has(s)) nuevos.delete(s);
    else nuevos.add(s);
    this.semaforos.set(nuevos);
    this.cargar();
  }

  cargar(): void {
    const base = this.parametrosBase();
    this.cargando.set(true);
    this.error.set('');
    this.api.get<Record<string, number>>('semaforos', base).subscribe({ next: (c) => this.conteo.set(c), error: () => this.conteo.set({}) });
    this.api.get<PedidoItem[]>('todos', {
      ...base, estatus: this.aplicado.estatus, desde: this.aplicado.desde, hasta: this.aplicado.hasta,
      semaforo: [...this.semaforos()].join(','), parcial: this.parcial(), orden: this.orden(), direccion: this.direccion(),
    }).subscribe({
      next: (l) => { this.pedidos.set(l); this.cargando.set(false); },
      error: (e) => { this.pedidos.set([]); this.error.set(e?.error?.mensaje ?? 'No se pudieron consultar los pedidos.'); this.cargando.set(false); },
    });
  }

  verCalendario(): void {
    this.vista.set('calendario');
    this.cargarCalendario();
  }

  cargarCalendario(): void {
    this.cargandoCalendario.set(true);
    this.errorCalendario.set('');
    this.mesesAbiertos.set(new Set());
    this.api.get<EntregasMes[]>('entregas/por-mes', {
      ...this.parametrosBase(), estatus: this.aplicado.estatus, desde: this.mesInicio(), meses: this.meses(),
    }).subscribe({
      next: (l) => { this.entregas.set(l); this.cargandoCalendario.set(false); },
      error: (e) => { this.entregas.set([]); this.errorCalendario.set(e?.error?.mensaje ?? 'No se pudieron consultar las entregas.'); this.cargandoCalendario.set(false); },
    });
  }

  moverCalendario(n: number): void {
    this.mesInicio.set(moverMes(this.mesInicio(), n));
    this.cargarCalendario();
  }

  alternarMes(m: EntregasMes): void {
    const llave = m.anio * 100 + m.mes;
    const nuevos = new Set(this.mesesAbiertos());
    if (nuevos.has(llave)) nuevos.delete(llave);
    else nuevos.add(llave);
    this.mesesAbiertos.set(nuevos);
  }

  mesAbierto(m: EntregasMes): boolean {
    return this.mesesAbiertos().has(m.anio * 100 + m.mes);
  }

  cuenta(m: EntregasMes, s: Semaforo): number {
    return m.pedidos.filter((p) => semaforo(p) === s).length;
  }

  filasMes(m: EntregasMes): Fila[] {
    return m.pedidos.map((p) => ({
      id: p.id, semaforo: semaforo(p), fechaEntrega: fechaTexto(p.fechaEntrega), folio: p.folio, proveedor: nombreProveedor(p),
      contrato: p.noContratoInterno, estado: textoSemaforo(p), importe: pesos(p.importe),
    }));
  }

  abrir(f: Fila): void {
    const p = this.buscar(Number(f['id']));
    if (!p) return;
    this.sancionesDe.set(null);
    this.elegido.set(p);
    desplazar('detalle-pedido');
  }

  celda(e: { fila: Fila; columna: string }): void {
    const p = this.buscar(Number(e.fila['id']));
    if (p && e.columna === 'sancion') this.verSanciones(p);
  }

  verSanciones(p: PedidoItem): void {
    this.sancionesDe.set(p);
    desplazar('sanciones-pedido');
  }

  private buscar(id: number): PedidoItem | undefined {
    return this.pedidos().find((p) => p.id === id) ?? this.entregas().flatMap((m) => m.pedidos).find((p) => p.id === id);
  }

  /** Filtros que también aplican al conteo por semáforo (sin estatus, fechas ni semáforo, igual que SIGEPA). */
  private parametrosBase() {
    const a = this.aplicado;
    return { busqueda: a.busqueda.trim(), proveedor: a.proveedor, proyecto: a.proyecto.trim(), contrato: a.contrato.trim(),
      ejercicio: a.contrato.trim() ? a.ejercicio.trim() : '', clave: a.clave.trim() };
  }

  private fila(p: PedidoItem): Fila {
    const s = p.sancion;
    return {
      id: p.id, semaforo: semaforo(p), folio: p.folio, proveedor: nombreProveedor(p), proveedorClave: p.proveedor,
      contrato: p.noContratoInterno ?? 'Sin contrato', procedimiento: p.noProcedimiento,
      fechaRequerida: fechaTexto(p.fechaRequerida), fechaEntrega: fechaTexto(p.fechaEntrega),
      fechaRealEntrega: fechaTexto(p.fechaRealEntrega), tipoLicitacion: p.tipoLicitacion, proyecto: p.proyecto,
      importe: pesos(p.importe), estatus: p.estatus, estado: textoSemaforo(p),
      sancion: s ? pesos(totalSancion(p)) : null,
      diasAtraso: s ? `${s.diasAtraso}${s.enCurso ? ' · en curso' : ''}` : null,
      plazo: etiquetaPlazoSancion(p),
    };
  }
}

/** Lleva la vista a la sección que se acaba de abrir (después de que Angular la dibuje). */
function desplazar(id: string): void {
  setTimeout(() => document.getElementById(id)?.scrollIntoView({ behavior: 'smooth', block: 'start' }));
}
