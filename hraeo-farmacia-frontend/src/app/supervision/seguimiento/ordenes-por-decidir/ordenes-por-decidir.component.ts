import { ChangeDetectorRef, Component, EventEmitter, Input, OnDestroy, OnInit, Output, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Subscription } from 'rxjs';
import { SeguimientoService } from '../seguimiento.service';
import { DIAS_AVISO_SIN_AVANCE, OrdenSancion, situacionOrden } from '../seguimiento.models';
import { PaginacionComponent } from '../comun/paginacion/paginacion.component';
import { ExportacionService, FiltroExportacion, OpcionesExportacion } from '../exportacion.service';
import { dinero, fechaTexto, mensajeError } from '../seguimiento-utilidades';
import { DecidirOrdenesComponent } from '../decidir-ordenes/decidir-ordenes.component';
import { diferenciaLimites, etiquetaPlazoSancion } from '../plazos';

/** Columnas que se pueden ordenar. dias: días que se cobran y, a igualdad, días desde el límite. */
type OrdenOrdenes = 'limiteNatural' | 'limiteErp' | 'dias' | 'pena';

/**
 * Pasos de órdenes de suministro de Seguimiento de sanciones:
 * - ② Decidir cancelación: órdenes de las que no llegó nada en su día de decisión (el siguiente a los días que se cobran). Farmacia
 *   decide si la cancela (va al oficio de cancelación con la pena del tope) o no (se sigue esperando la entrega). Es
 *   discreción del personal: la plataforma siempre pregunta. La cancelación en el ERP la hace quien corresponda.
 * - ③ Esperando entrega: órdenes que pasaron el tope sin llegar completas y no se cancelaron. Su oficio de pena se emite
 *   cuando llegue el pedido. Las que se decidió esperar y siguen sin llegar nada se pueden cancelar después (la decisión
 *   anterior queda en el historial); las que llevan más de DIAS_AVISO_SIN_AVANCE días se marcan para revisarlas.
 */
@Component({
  selector: 'app-ordenes-por-decidir',
  standalone: true,
  imports: [CommonModule, PaginacionComponent, DecidirOrdenesComponent],
  templateUrl: './ordenes-por-decidir.component.html',
  styleUrl: './ordenes-por-decidir.component.scss'
})
export class OrdenesPorDecidirComponent implements OnInit, OnDestroy {
  /**
   * Filtros de la pantalla: el texto (folio de un «Ir a…» o la búsqueda por etapa activa), la fecha límite natural
   * desde / hasta ('' = sin límite) y los pedidos de la liga del correo.
   */
  @Input() busqueda = '';
  @Input() desde = '';
  @Input() hasta = '';
  @Input() pedidos: number[] = [];
  /** Qué lista muestra. */
  @Input() modo: 'POR_DECIDIR' | 'SIN_AVANCES' = 'POR_DECIDIR';
  /** Se registró una decisión: la pantalla actualiza los conteos de los pasos y ④ Emitir oficio. */
  @Output() decidido = new EventEmitter<OrdenSancion>();
  @Output() verPedido = new EventEmitter<number>();

  private readonly servicio = inject(SeguimientoService);
  private readonly cdr = inject(ChangeDetectorRef);
  private readonly exportacion = inject(ExportacionService);
  private sub?: Subscription;

  readonly dinero = dinero;
  readonly fechaTexto = fechaTexto;
  readonly situacion = situacionOrden;
  readonly plazo = etiquetaPlazoSancion;
  readonly diferencia = diferenciaLimites;
  readonly diasAviso = DIAS_AVISO_SIN_AVANCE;

  ordenes: OrdenSancion[] = [];
  cargando = true;
  error: string | null = null;
  pagina = 1;
  porPagina = 25;
  /** Por omisión, la fecha límite más reciente primero. */
  orden: OrdenOrdenes = 'limiteNatural';
  direccion: 'asc' | 'desc' = 'desc';

  /** Órdenes en el modal «Decidir órdenes». El aviso de lo decidido lo da la pantalla. */
  decidiendo: OrdenSancion[] | null = null;
  /** El modal es «Cancelar orden» (una que se decidió esperar). */
  cancelandoDespues = false;

  ngOnInit(): void {
    this.cargar();
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
  }

  cargar(): void {
    this.sub?.unsubscribe();
    this.cargando = true;
    this.error = null;
    const lista$ = this.modo === 'SIN_AVANCES' ? this.servicio.getOrdenesSinAvance() : this.servicio.getOrdenesPorDecidir();
    this.sub = lista$.subscribe({
      next: lista => {
        this.ordenes = lista;
        this.cargando = false;
        this.cdr.markForCheck();
      },
      error: (e: HttpErrorResponse) => {
        this.error = mensajeError(e, this.modo === 'SIN_AVANCES' ? 'No fue posible cargar las órdenes que se esperan.'
          : 'No fue posible cargar las órdenes por decidir.');
        this.cargando = false;
        this.cdr.markForCheck();
      }
    });
  }

  /** Filtradas por la liga del correo, el texto y la fecha límite natural (en el navegador: ya vienen todas). */
  get filtradas(): OrdenSancion[] {
    const q = this.busqueda.trim().toLowerCase();
    return this.ordenes.filter(o =>
      (!this.pedidos.length || this.pedidos.includes(o.pedidoId))
      && (!q || [o.folio, o.ordenSuministro, o.proveedor, o.contrato].some(v => (v ?? '').toLowerCase().includes(q)))
      && (!this.desde || o.limiteNatural >= this.desde)
      && (!this.hasta || o.limiteNatural <= this.hasta));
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

  abrir(orden: OrdenSancion): void {
    this.cancelandoDespues = false;
    this.decidiendo = [orden];
  }

  /** Se decidió esperarla y sigue sin llegar nada: todavía se puede cancelar. */
  cancelableDespues(o: OrdenSancion): boolean {
    return o.decision === 'SANCIONAR' && o.situacion === 'SIN_ENTREGAR' && o.pedidoSinEntregas;
  }

  cancelarDespues(orden: OrdenSancion): void {
    this.cancelandoDespues = true;
    this.decidiendo = [orden];
  }

  /** Lleva más de DIAS_AVISO_SIN_AVANCE días después de su fecha límite sin llegar completa. */
  antigua(o: OrdenSancion): boolean {
    return this.modo === 'SIN_AVANCES' && o.dia > DIAS_AVISO_SIN_AVANCE;
  }

  /** Cuántas de las consultadas llevan más de DIAS_AVISO_SIN_AVANCE días y cuántas de ellas se pueden cancelar. */
  get antiguas(): { total: number; cancelables: number } {
    const lista = this.filtradas.filter(o => this.antigua(o));
    return { total: lista.length, cancelables: lista.filter(o => this.cancelableDespues(o)).length };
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
        'Límite (15 días naturales)': fechaTexto(o.limiteNatural),
        'Límite ERP': fechaTexto(o.limiteErp),
        Situación: situacionOrden(o)
      };
      if (this.modo === 'SIN_AVANCES') {
        fila['Decisión'] = this.cancelableDespues(o)
          ? 'No cancelar (esperar)'
          : 'Llegó una parte del pedido; su oficio de pena ya se emitió';
      }
      fila['Días desde el límite'] = o.dia;
      fila['Días que se cobran'] = o.diasSancion;
      fila['Pena calculada'] = o.pena;
      return fila;
    });
  }

  private tituloExportacion(): string {
    return this.modo === 'POR_DECIDIR' ? 'Órdenes por decidir' : 'Órdenes esperando entrega';
  }

  private nombreArchivo(): string {
    return this.modo === 'POR_DECIDIR' ? 'Ordenes_por_decidir' : 'Ordenes_esperando_entrega';
  }

  private opcionesExportacion(): OpcionesExportacion {
    const filtros: FiltroExportacion[] = [];
    if (this.busqueda.trim()) filtros.push({ etiqueta: 'Búsqueda', valor: this.busqueda.trim() });
    if (this.desde) filtros.push({ etiqueta: 'Límite desde', valor: fechaTexto(this.desde) });
    if (this.hasta) filtros.push({ etiqueta: 'Límite hasta', valor: fechaTexto(this.hasta) });
    if (this.pedidos.length) {
      filtros.push({ etiqueta: 'Pedidos del correo', valor: `${this.pedidos.length} pedido(s)` });
    }
    const titulo = this.tituloExportacion();
    return {
      titulo,
      descripcion: this.modo === 'POR_DECIDIR'
        ? 'Órdenes de suministro que requieren decidir si se cancelan o se siguen esperando.'
        : 'Órdenes de suministro que siguen esperando entrega después de vencer el plazo de sanción.',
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
