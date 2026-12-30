import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuditoriaApi } from '../reportes/auditoria-api';
import { fechaCorta } from '../reportes/reporte';
import { AYUDA_FECHA_LIMITE } from '../seguimiento/seguimiento-utilidades';
import { Columna, Fila, TablaReporte } from '../reportes/tabla-reporte';

interface ProveedorResumen {
  clave: string; nombre: string | null; rfc: string | null; contratos: number; pedidos: number;
  pedidosConSancion: number; totalSancion: number;
}
interface PeriodoContrato {
  compraId: number; contrato: string | null; tipoPeriodo: string; ejercicio: number | null; procedimiento: string | null;
  estatus: string; importeMaximo: number | null; importeRecibido: number | null;
}
interface PedidoConSancion {
  compraId: number; folio: string; contrato: string | null; fechaEntrega: string | null; fechaLimite: string | null;
  estatus: string; diasAtraso: number; enCurso: boolean; pena: number; deduccion: number; total: number;
}
interface ProveedorDetalle { proveedor: ProveedorResumen; contratos: PeriodoContrato[]; sanciones: PedidoConSancion[] }

type FiltroSancion = 'TODOS' | 'CON' | 'SIN';

const pesos = (v: number | null | undefined): number | null => (v === null || v === undefined ? null : Math.round(v * 100) / 100);

// Proveedores de medicinas (módulo de SIGEPA integrado a SICOMED): contratos, pedidos y sanciones por atraso. Las
// sanciones son informativas: la plataforma solo las reporta, no aplica ni descuenta nada.
@Component({
  selector: 'app-proveedores-reporte',
  imports: [FormsModule, TablaReporte],
  styleUrls: ['../../almacen/recepcion-almacen/recepcion-comun.css', '../../almacen/despacho/despacho-comun.css', '../reportes/reportes.css'],
  styles: [`.ayuda-hover { cursor: help; text-decoration: underline dotted; text-underline-offset: 3px; }`],
  template: `
    <header class="screen-heading">
      <p class="eyebrow">Abasto · Solo lectura</p>
      <h1>Proveedores</h1>
      <p>Proveedores con contratos o pedidos de medicinas: Da clic en un proveedor para ver sus contratos y pedidos.</p>
    </header>

    <section class="card">
      <div class="card-heading">
        <div>
          <p class="eyebrow">Contratos y pedidos de Intelisis</p>
          <h2>Proveedores de medicinas</h2>
        </div>
        <div class="counters">
          <span>{{ filas().length }} proveedores</span>
          <span>{{ pedidosConSancion() }} pedidos con sanción</span>
          <span class="danger">{{ totalSancion() }} en sanciones</span>
        </div>
      </div>

      <div class="report-filters">
        <input [ngModel]="buscar()" (ngModelChange)="buscar.set($event)" placeholder="Nombre, clave o RFC del proveedor" />
        <select [ngModel]="sancion()" (ngModelChange)="sancion.set($event)">
          <option value="TODOS">Todos los proveedores</option>
          <option value="CON">Con pedidos con sanción</option>
          <option value="SIN">Sin pedidos con sanción</option>
        </select>
        <button type="button" class="link-button" (click)="buscar.set(''); sancion.set('TODOS')">Limpiar</button>
        <button type="button" class="export-button" (click)="cargar()" [disabled]="cargando()">{{ cargando() ? 'Consultando…' : 'Actualizar' }}</button>
      </div>
      @if (error()) { <div class="message error">{{ error() }}</div> }
      <app-tabla-reporte id="proveedores" titulo="Proveedores de medicinas" [columnas]="columnas" [filas]="filas()"
        [clicable]="true" [resaltar]="esElegido" (elegir)="abrir($event)"
        [vacio]="cargando() ? 'Consultando proveedores…' : 'No hay proveedores con estos filtros.'" />
    </section>

    @if (elegido()) {
      <section class="card">
        <div class="card-heading">
          <div>
            <p class="eyebrow">Clave {{ elegido()!.clave }}{{ elegido()!.rfc ? ' · RFC ' + elegido()!.rfc : '' }}</p>
            <h2>{{ elegido()!.nombre || 'Proveedor sin nombre' }}</h2>
          </div>
          <button type="button" class="link-button" (click)="cerrar()">Cerrar</button>
        </div>
        @if (errorDetalle()) { <div class="message error">{{ errorDetalle() }}</div> }

        <h3>Contratos de medicinas</h3>
        <p class="hint">Cada bolsa (Contrato Abierto, Plurianual, Ampliación) es un periodo con sus propios máximos; no se suman
          años. Recibido: solo las entradas confirmadas (concluidas) de los pedidos que consumen la bolsa.</p>
        <app-tabla-reporte id="proveedor-contratos" [titulo]="'Contratos de ' + (elegido()!.nombre || elegido()!.clave)"
          [columnas]="columnasContratos" [filas]="contratos()"
          [vacio]="cargandoDetalle() ? 'Cargando…' : 'No hay contratos de medicinas.'" />

        <h3>Pedidos con sanción</h3>
        <p class="hint">La pena corre por día desde la <span class="ayuda-hover" [title]="ayudaFechaLimite">fecha límite</span>
          hasta los días máximos (4 por omisión); la pena es solo de lo que llegó tarde y la deducción, de lo que no llegó.</p>
        <app-tabla-reporte id="proveedor-sanciones" [titulo]="'Sanciones de ' + (elegido()!.nombre || elegido()!.clave)"
          [columnas]="columnasSanciones" [filas]="sanciones()"
          [vacio]="cargandoDetalle() ? 'Cargando…' : 'Este proveedor no tiene pedidos con sanción.'" />
      </section>
    }
  `,
})
export class ProveedoresReporte {
  private readonly api = inject(AuditoriaApi);

  readonly ayudaFechaLimite = AYUDA_FECHA_LIMITE;
  readonly proveedores = signal<ProveedorResumen[]>([]);
  readonly cargando = signal(false);
  readonly error = signal('');
  readonly buscar = signal('');
  readonly sancion = signal<FiltroSancion>('TODOS');

  readonly elegido = signal<ProveedorResumen | null>(null);
  readonly detalle = signal<ProveedorDetalle | null>(null);
  readonly cargandoDetalle = signal(false);
  readonly errorDetalle = signal('');

  readonly columnas: Columna[] = [
    { id: 'clave', titulo: 'Clave' },
    { id: 'nombre', titulo: 'Proveedor' },
    { id: 'rfc', titulo: 'RFC' },
    { id: 'contratos', titulo: 'Contratos', numero: true },
    { id: 'pedidos', titulo: 'Pedidos', numero: true },
    { id: 'pedidosConSancion', titulo: 'Pedidos con sanción', numero: true },
    { id: 'totalSancion', titulo: 'Sanciones reportadas ($)', numero: true },
  ];
  readonly columnasContratos: Columna[] = [
    { id: 'contrato', titulo: 'Contrato' },
    { id: 'periodo', titulo: 'Tipo · ejercicio' },
    { id: 'procedimiento', titulo: 'Procedimiento' },
    { id: 'estatus', titulo: 'Estatus' },
    { id: 'importeMaximo', titulo: 'Máximo ($)', numero: true },
    { id: 'importeRecibido', titulo: 'Recibido ($)', numero: true },
    { id: 'porcentaje', titulo: '% recibido' },
  ];
  readonly columnasSanciones: Columna[] = [
    { id: 'folio', titulo: 'Pedido' },
    { id: 'contrato', titulo: 'Contrato' },
    { id: 'fechaLimite', titulo: 'Fecha límite' },
    { id: 'fechaEntrega', titulo: 'Límite Intelisis' },
    { id: 'estatus', titulo: 'Estatus' },
    { id: 'diasAtraso', titulo: 'Días de atraso', numero: true },
    { id: 'pena', titulo: 'Pena ($)', numero: true },
    { id: 'deduccion', titulo: 'Deducción ($)', numero: true },
    { id: 'total', titulo: 'Total ($)', numero: true },
  ];

  readonly visibles = computed(() => {
    const texto = this.buscar().trim().toLowerCase();
    const filtro = this.sancion();
    return this.proveedores().filter((p) =>
      (filtro === 'TODOS' || (filtro === 'CON') === p.pedidosConSancion > 0)
      && (!texto || `${p.clave} ${p.nombre ?? ''} ${p.rfc ?? ''}`.toLowerCase().includes(texto)));
  });
  readonly filas = computed<Fila[]>(() => this.visibles().map((p) => ({
    clave: p.clave, nombre: p.nombre ?? 'Sin nombre', rfc: p.rfc, contratos: p.contratos, pedidos: p.pedidos,
    pedidosConSancion: p.pedidosConSancion, totalSancion: pesos(p.totalSancion),
  })));
  readonly pedidosConSancion = computed(() => this.visibles().reduce((s, p) => s + p.pedidosConSancion, 0).toLocaleString('es-MX'));
  readonly totalSancion = computed(() => this.visibles().reduce((s, p) => s + p.totalSancion, 0)
    .toLocaleString('es-MX', { style: 'currency', currency: 'MXN' }));

  readonly contratos = computed<Fila[]>(() => (this.detalle()?.contratos ?? []).map((c) => ({
    contrato: c.contrato ?? 'Sin número',
    periodo: c.tipoPeriodo + (c.ejercicio ? ` · ${c.ejercicio}` : ''),
    procedimiento: c.procedimiento,
    estatus: c.estatus,
    importeMaximo: pesos(c.importeMaximo),
    importeRecibido: pesos(c.importeRecibido),
    porcentaje: c.importeMaximo && c.importeRecibido !== null
      ? `${((c.importeRecibido / c.importeMaximo) * 100).toLocaleString('es-MX', { maximumFractionDigits: 1 })} %` : null,
  })));
  readonly sanciones = computed<Fila[]>(() => (this.detalle()?.sanciones ?? []).map((s) => ({
    folio: s.folio,
    contrato: s.contrato ?? 'Sin contrato',
    fechaLimite: fechaCorta(s.fechaLimite),
    fechaEntrega: fechaCorta(s.fechaEntrega),
    estatus: s.estatus + (s.enCurso ? ' · en curso' : ''),
    diasAtraso: s.diasAtraso,
    pena: pesos(s.pena),
    deduccion: pesos(s.deduccion),
    total: pesos(s.total),
  })));

  readonly esElegido = (f: Fila): boolean => f['clave'] === this.elegido()?.clave;

  constructor() {
    this.cargar();
  }

  cargar(): void {
    this.cargando.set(true);
    this.error.set('');
    this.api.get<ProveedorResumen[]>('proveedores').subscribe({
      next: (l) => { this.proveedores.set(l); this.cargando.set(false); },
      error: (e) => { this.error.set(e?.error?.mensaje ?? 'No se pudieron consultar los proveedores.'); this.cargando.set(false); },
    });
  }

  abrir(fila: Fila): void {
    const proveedor = this.proveedores().find((p) => p.clave === fila['clave']) ?? null;
    if (!proveedor) return;
    this.elegido.set(proveedor);
    this.detalle.set(null);
    this.errorDetalle.set('');
    this.cargandoDetalle.set(true);
    this.api.get<ProveedorDetalle>('proveedores/detalle', { clave: proveedor.clave }).subscribe({
      next: (d) => { this.detalle.set(d); this.cargandoDetalle.set(false); },
      error: (e) => { this.errorDetalle.set(e?.error?.mensaje ?? 'No se pudo consultar el proveedor.'); this.cargandoDetalle.set(false); },
    });
  }

  cerrar(): void {
    this.elegido.set(null);
    this.detalle.set(null);
  }
}
