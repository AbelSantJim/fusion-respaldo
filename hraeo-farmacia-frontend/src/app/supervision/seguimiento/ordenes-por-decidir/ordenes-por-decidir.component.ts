import { ChangeDetectorRef, Component, EventEmitter, Input, OnDestroy, OnInit, Output, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Subscription } from 'rxjs';
import { SeguimientoService } from '../seguimiento.service';
import { OrdenSancion, diasParaVencer, prorrogaVencida, situacionOrden } from '../seguimiento.models';
import { PaginacionComponent } from '../comun/paginacion/paginacion.component';
import { ExportacionService, FiltroExportacion, OpcionesExportacion } from '../exportacion.service';
import { AYUDA_FECHA_LIMITE, dinero, fechaTexto, mensajeError } from '../seguimiento-utilidades';
import { AccionDecision, DecidirOrdenesComponent } from '../decidir-ordenes/decidir-ordenes.component';
import { diferenciaLimites, etiquetaPlazoSancion } from '../plazos';

/** Columnas que se pueden ordenar. dias: días que se cobran y, a igualdad, días desde el límite. */
type OrdenOrdenes = 'limiteNatural' | 'limiteErp' | 'dias' | 'pena' | 'esperarHasta';

/** Una prórroga que vence en tantos días o menos se resalta. */
const DIAS_POR_VENCER = 3;

/**
 * Etapas de órdenes de suministro de Seguimiento de sanciones (28/12/2026):
 * - «¿Cancelar o esperar?» (POR_DECIDIR): órdenes que no llegaron completas en su día de decisión (el siguiente a los
 *   días que se cobran) o a las que se les venció la prórroga. Farmacia decide si la cancela (oficio de pena y de
 *   deductiva) o la espera hasta una fecha (prórroga; su oficio de pena sale ese día). La cancelación en el ERP la hace
 *   quien corresponda.
 * - «Con prórroga» (PRORROGA): órdenes que se decidió esperar hasta una fecha que todavía no pasa. Se puede cambiar la
 *   fecha o cancelarlas (la decisión anterior queda en el historial). Si la fecha pasa sin que lleguen completas, vuelven
 *   a «¿Cancelar o esperar?».
 */
@Component({
  selector: 'app-ordenes-por-decidir',
  standalone: true,
  imports: [CommonModule, PaginacionComponent, DecidirOrdenesComponent],
  templateUrl: './ordenes-por-decidir.component.html',
  styleUrl: './ordenes-por-decidir.component.scss'
})
export class OrdenesPorDecidirComponent implements OnInit, OnDestroy {
  /** Filtros de la pantalla: el folio de un «Ir a…» y los pedidos de la liga del correo. */
  @Input() busqueda = '';
  @Input() pedidos: number[] = [];
  /** Qué lista muestra. */
  @Input() modo: 'POR_DECIDIR' | 'PRORROGA' = 'POR_DECIDIR';
  /** Se registró una decisión: la pantalla actualiza los conteos de las etapas y «Oficios por emitir». */
  @Output() decidido = new EventEmitter<OrdenSancion>();
  @Output() verPedido = new EventEmitter<number>();

  private readonly servicio = inject(SeguimientoService);
  private readonly cdr = inject(ChangeDetectorRef);
  private readonly exportacion = inject(ExportacionService);
  private sub?: Subscription;

  readonly dinero = dinero;
  readonly fechaTexto = fechaTexto;
  readonly ayudaFechaLimite = AYUDA_FECHA_LIMITE;
  readonly situacion = situacionOrden;
  readonly plazo = etiquetaPlazoSancion;
  readonly diferencia = diferenciaLimites;
  readonly vencida = prorrogaVencida;
  readonly paraVencer = diasParaVencer;
  readonly diasPorVencer = DIAS_POR_VENCER;

  ordenes: OrdenSancion[] = [];
  cargando = true;
  error: string | null = null;
  pagina = 1;
  porPagina = 25;
  /** Por omisión, la fecha límite más reciente primero; con prórroga, la que vence antes. */
  orden: OrdenOrdenes = 'limiteNatural';
  direccion: 'asc' | 'desc' = 'desc';

  /** Órdenes en el modal «Decidir órdenes». El aviso de lo decidido lo da la pantalla. */
  decidiendo: OrdenSancion[] | null = null;
  accion: AccionDecision = 'DECIDIR';

  ngOnInit(): void {
    if (this.modo === 'PRORROGA') {
      this.orden = 'esperarHasta';
      this.direccion = 'asc';
    }
    this.cargar();
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
  }

  cargar(): void {
    this.sub?.unsubscribe();
    this.cargando = true;
    this.error = null;
    const lista$ = this.modo === 'PRORROGA' ? this.servicio.getOrdenesEnProrroga() : this.servicio.getOrdenesPorDecidir();
    this.sub = lista$.subscribe({
      next: lista => {
        this.ordenes = lista;
        this.cargando = false;
        this.cdr.markForCheck();
      },
      error: (e: HttpErrorResponse) => {
        this.error = mensajeError(e, this.modo === 'PRORROGA' ? 'No fue posible cargar las órdenes con prórroga.'
          : 'No fue posible cargar las órdenes por decidir.');
        this.cargando = false;
        this.cdr.markForCheck();
      }
    });
  }

  /** Filtradas por la liga del correo y el folio (en el navegador: ya vienen todas). */
  get filtradas(): OrdenSancion[] {
    const q = this.busqueda.trim().toLowerCase();
    return this.ordenes.filter(o =>
      (!this.pedidos.length || this.pedidos.includes(o.pedidoId))
      && (!q || [o.folio, o.ordenSuministro, o.proveedor, o.contrato].some(v => (v ?? '').toLowerCase().includes(q))));
  }

  get pagina_(): OrdenSancion[] {
    const inicio = (this.pagina - 1) * this.porPagina;
    return this.ordenadas.slice(inicio, inicio + this.porPagina);
  }

  /** Las filtradas en el orden elegido; las filas sin fecha van siempre al final. */
  private get ordenadas(): OrdenSancion[] {
    const signo = this.direccion === 'asc' ? 1 : -1;
    const valor = (o: OrdenSancion): (string | number | null)[] => {
      switch (this.orden) {
        case 'limiteNatural': return [o.limiteNatural];
        case 'limiteErp': return [o.limiteErp];
        case 'dias': return [o.diasSancion, o.dia];
        case 'pena': return [o.pena];
        case 'esperarHasta': return [o.esperarHasta];
      }
    };
    return [...this.filtradas].sort((a, b) => {
      const x = valor(a);
      const y = valor(b);
      for (let i = 0; i < x.length; i++) {
        if (x[i] == null || y[i] == null) {
          if (x[i] == null && y[i] == null) continue;
          return x[i] == null ? 1 : -1;
        }
        if (x[i]! < y[i]!) return -signo;
        if (x[i]! > y[i]!) return signo;
      }
      return 0;
    });
  }

  /** El primer clic ordena (lo más reciente o lo mayor primero) y el siguiente invierte. Vuelve a la primera página. */
  ordenar(campo: OrdenOrdenes): void {
    if (this.orden === campo) {
      this.direccion = this.direccion === 'asc' ? 'desc' : 'asc';
    } else {
      this.orden = campo;
      this.direccion = 'desc';
    }
    this.pagina = 1;
  }

  icono(campo: OrdenOrdenes): string {
    if (this.orden !== campo) return 'bi-arrow-down-up';
    return this.direccion === 'asc' ? 'bi-caret-up-fill' : 'bi-caret-down-fill';
  }

  aria(campo: OrdenOrdenes): string | null {
    if (this.orden !== campo) return null;
    return this.direccion === 'asc' ? 'ascending' : 'descending';
  }

  cambiarPorPagina(n: number): void {
    this.porPagina = n;
    this.pagina = 1;
  }

  /** Abre el modal: decidir (cancelar o esperar), cambiar la fecha de la prórroga o cancelar una con prórroga. */
  abrir(orden: OrdenSancion, accion: AccionDecision = 'DECIDIR'): void {
    this.accion = accion;
    this.decidiendo = [orden];
  }

  /** Su prórroga vence en DIAS_POR_VENCER días o menos. */
  porVencer(o: OrdenSancion): boolean {
    const d = diasParaVencer(o);
    return this.modo === 'PRORROGA' && d != null && d <= DIAS_POR_VENCER;
  }

  textoVence(o: OrdenSancion): string {
    const d = diasParaVencer(o);
    return d == null ? '' : d <= 0 ? 'Vence hoy' : d === 1 ? 'Vence mañana' : `Faltan ${d} días`;
  }

  /** Cuántas de las consultadas tienen la prórroga vencida (por decidir) o por vencer (con prórroga). */
  get resaltadas(): number {
    return this.filtradas.filter(o => this.modo === 'PRORROGA' ? this.porVencer(o) : prorrogaVencida(o)).length;
  }

  exportarExcel(): void {
    const filas = this.filasExportacion();
    if (!filas.length) return;
    this.exportacion.previsualizarExcel(filas, this.nombreArchivo(), this.opcionesExportacion());
  }

  exportarPdf(): void {
    const filas = this.filasExportacion();
    if (!filas.length) return;
    const encabezados = Object.keys(filas[0]);
    this.exportacion.previsualizarPdf(this.tituloExportacion(), encabezados,
      filas.map(fila => encabezados.map(encabezado => encabezado === 'Pena calculada'
        ? dinero(Number(fila[encabezado]))
        : String(fila[encabezado] ?? ''))),
      this.opcionesExportacion());
  }

  private filasExportacion(): Record<string, unknown>[] {
    return this.ordenadas.map(o => {
      const fila: Record<string, unknown> = {
        Pedido: o.folio ?? '—',
        'Orden de suministro': o.ordenSuministro || 'Sin orden',
        Proveedor: o.proveedor ?? '—',
        'Fecha límite': fechaTexto(o.limiteNatural),
        'Límite ERP': fechaTexto(o.limiteErp),
        Situación: situacionOrden(o) + (prorrogaVencida(o) ? ` (prórroga vencida el ${fechaTexto(o.esperarHasta)})` : '')
      };
      if (this.modo === 'PRORROGA') {
        fila['Esperar hasta'] = fechaTexto(o.esperarHasta);
        fila['Vence'] = this.textoVence(o);
      }
      fila['Días desde el límite'] = o.dia;
      fila['Días que se cobran'] = o.diasSancion;
      fila['Pena calculada'] = o.pena;
      return fila;
    });
  }

  private tituloExportacion(): string {
    return this.modo === 'POR_DECIDIR' ? 'Órdenes por decidir' : 'Órdenes con prórroga';
  }

  private nombreArchivo(): string {
    return this.modo === 'POR_DECIDIR' ? 'Ordenes_por_decidir' : 'Ordenes_con_prorroga';
  }

  private opcionesExportacion(): OpcionesExportacion {
    const filtros: FiltroExportacion[] = [];
    if (this.busqueda.trim()) filtros.push({ etiqueta: 'Búsqueda', valor: this.busqueda.trim() });
    if (this.pedidos.length) {
      filtros.push({ etiqueta: 'Pedidos del correo', valor: `${this.pedidos.length} pedido(s)` });
    }
    const titulo = this.tituloExportacion();
    return {
      titulo,
      descripcion: this.modo === 'POR_DECIDIR'
        ? 'Órdenes de suministro que requieren decidir si se cancelan o se esperan hasta una fecha.'
        : 'Órdenes de suministro que se decidió esperar hasta una fecha (prórroga) y todavía no llegan completas.',
      filtros,
      nota: 'La pena calculada es informativa; la plataforma no aplica ni descuenta sanciones.',
      registrosTotales: this.filtradas.length
    };
  }

  /** Una orden guardada en el modal: sale de la lista y la pantalla avisa a qué paso se fue. */
  ordenGuardada(o: OrdenSancion): void {
    this.ordenes = this.ordenes.filter(x => !(x.pedidoId === o.pedidoId && x.ordenSuministro === o.ordenSuministro));
    if ((this.pagina - 1) * this.porPagina >= this.filtradas.length && this.pagina > 1) this.pagina--;
    this.decidido.emit(o);
    this.cdr.markForCheck();
  }

  nombreOrden(o: OrdenSancion): string {
    return o.ordenSuministro ? `Orden ${o.ordenSuministro}` : 'Los renglones sin orden de suministro';
  }
}
