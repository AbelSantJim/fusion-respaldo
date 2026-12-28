import { ChangeDetectorRef, Component, OnDestroy, OnInit, ViewChild, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, ParamMap, Router } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { Subscription } from 'rxjs';
import { SeguimientoService } from './seguimiento.service';
import { PaginacionComponent } from './comun/paginacion/paginacion.component';
import { ColumnasComponent } from './comun/columnas/columnas.component';
import { SeleccionColumnas } from './comun/columnas/columnas';
import { ExportacionService } from './exportacion.service';
import {
  ETAPAS,
  EtapaSancion,
  Expediente,
  ExpedienteResumen,
  ResumenSeguimiento,
  OrdenExpedientes,
  OrdenSancion,
  SancionPendiente,
  TIPOS_OFICIO,
  TipoOficio,
  etapaInfo,
  ULTIMO_PASO
} from './seguimiento.models';
import { ReportarSancionComponent } from './reportar-sancion/reportar-sancion.component';
import { ExpedienteDetalleComponent } from './expediente-detalle/expediente-detalle.component';
import { OficioWordComponent } from './oficio-word/oficio-word.component';
import { PedidoDetalle } from '../pedidos/pedido-detalle';
import { PedidoItem, PedidosApi } from '../pedidos/pedidos-api';
import { EstadoSancionComponent } from './estado-sancion/estado-sancion.component';
import { OrdenesPorDecidirComponent } from './ordenes-por-decidir/ordenes-por-decidir.component';
import { PasoSancion, PasosSancionComponent } from './pasos-sancion/pasos-sancion.component';
import { dinero, fechaTexto, mensajeError, pasoDePendiente, registroTexto } from './seguimiento-utilidades';
import { diferenciaLimites, etiquetaPlazoSancion } from './plazos';
import { BusquedaGeneralComponent, FiltroPaso, IrAResultado } from './busqueda-general/busqueda-general.component';

/**
 * Lo que se ve: un paso de la barra (① a ④) o, en el paso ⑤, los expedientes en curso, estancados, concluidos, todos
 * o de una etapa.
 */
type Vista = 'CORRIENDO' | 'POR_DECIDIR' | 'SIN_AVANCES' | 'POR_REPORTAR'
  | 'EN_CURSO' | 'ESTANCADOS' | 'CONCLUIDAS' | 'TODOS' | EtapaSancion;

/** Pasos ① a ④ en el orden del proceso (el ⑤ son los expedientes). */
type PasoPedido = 'CORRIENDO' | 'POR_DECIDIR' | 'SIN_AVANCES' | 'POR_REPORTAR';
const ORDEN_PASOS: PasoPedido[] = ['CORRIENDO', 'POR_DECIDIR', 'SIN_AVANCES', 'POR_REPORTAR'];

/** Aviso tras una acción; ir = a qué paso se fue el pedido, con un botón para verlo ahí. */
interface Aviso {
  texto: string;
  ir?: { vista: Vista; folio: string | null; etiqueta: string };
}

/** Columnas de ① y ④ que se pueden ordenar (en el navegador: la lista viene completa). */
type OrdenPendientes = 'limiteNatural' | 'diasRetraso' | 'pena';

const ESTADO_PEDIDO: Record<SancionPendiente['estado'], string> = {
  SIGUE_ATRASADO: 'Entrega incompleta',
  ENTREGADO_CON_ATRASO: 'Llegó completa con atraso',
  ENTREGA_INCOMPLETA: 'Llegó incompleta',
  CERRADO_INCOMPLETO: 'Cerrado sin llegar todo',
  ORDENES_CANCELADAS: 'Órdenes canceladas'
};

/**
 * Seguimiento de sanciones, en cinco pasos secuenciales (barra de pasos): ① sanción corriendo, ② decidir cancelación,
 * ③ esperando entrega, ④ emitir oficio y ⑤ con Recursos Materiales (expedientes y sus 6 pasos). Cada pedido está en
 * un solo paso. Con ?reportar=<pedidoId> abre el reporte de ese pedido y con ?expediente=<id> abre el expediente (así
 * llegan desde Pedidos). Desde el correo de sanciones: ?pedidos=<ids> filtra a esos pedidos (y abre el primer paso donde
 * hay alguno) y ?pedido=<id> busca ese pedido en el paso donde está.
 */
@Component({
  selector: 'app-seguimiento-sanciones',
  standalone: true,
  imports: [CommonModule, FormsModule, PaginacionComponent, ReportarSancionComponent, ExpedienteDetalleComponent,
            OficioWordComponent, PedidoDetalle, ColumnasComponent, EstadoSancionComponent,
            OrdenesPorDecidirComponent, PasosSancionComponent, BusquedaGeneralComponent],
  templateUrl: './seguimiento-sanciones.component.html',
  styleUrl: './seguimiento-sanciones.component.scss'
})
export class SeguimientoSancionesComponent implements OnInit, OnDestroy {
  private readonly servicio = inject(SeguimientoService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly cdr = inject(ChangeDetectorRef);
  private readonly exportacion = inject(ExportacionService);
  private subs = new Subscription();
  private listaSub?: Subscription;

  readonly etapas = ETAPAS;
  readonly etapaInfo = etapaInfo;
  readonly dinero = dinero;
  readonly fechaTexto = fechaTexto;
  readonly registroTexto = registroTexto;
  readonly estadoPedido = ESTADO_PEDIDO;
  readonly plazoSancion = etiquetaPlazoSancion;
  readonly diferenciaLimites = diferenciaLimites;
  readonly tiposOficio = TIPOS_OFICIO;
  readonly ordenDeExpediente = ordenDeExpediente;

  /** Columnas de ① y ④; el Excel y el PDF salen con las mismas (botón "Columnas"). */
  readonly columnasPendientes = new SeleccionColumnas<SancionPendiente>('seguimiento-sanciones.por-reportar', [
    { clave: 'pedido', etiqueta: 'Pedido', valor: p => p.folio },
    { clave: 'tipo', etiqueta: 'Oficio', valor: p => TIPOS_OFICIO[p.tipo] },
    { clave: 'orden', etiqueta: 'Orden de suministro',
      valor: p => p.tipo === 'CANCELACION' ? 'Las canceladas' : p.ordenSuministro || 'Sin orden' },
    { clave: 'proveedor', etiqueta: 'Proveedor', valor: p => p.proveedor },
    { clave: 'contrato', etiqueta: 'Contrato', valor: p => p.contrato, marcada: false },
    { clave: 'fechaEntrega', etiqueta: 'Límite (15 días naturales)', valor: p => fechaTexto(p.limiteNatural) },
    { clave: 'limiteErp', etiqueta: 'Límite ERP', valor: p => fechaTexto(p.fechaEntrega) },
    { clave: 'situacion', etiqueta: 'Situación', valor: p => ESTADO_PEDIDO[p.estado] },
    { clave: 'dias', etiqueta: 'Días', campos: [{ etiqueta: 'Días de atraso', valor: p => p.diasRetraso },
                                                 { etiqueta: 'Días que se cobran', valor: p => p.diasAtraso }] },
    { clave: 'pena', etiqueta: 'Pena calculada', valor: p => p.pena, texto: p => dinero(p.pena) },
    { clave: 'ordenes', etiqueta: 'Órdenes del pedido', valor: p => p.ordenesSuministro, soloArchivo: true, marcada: false },
    { clave: 'deduccion', etiqueta: 'Deducción calculada', valor: p => p.deduccion, texto: p => dinero(p.deduccion),
      soloArchivo: true, marcada: false },
    { clave: 'corte', etiqueta: 'Calculado al', valor: p => fechaTexto(p.fechaCorte), soloArchivo: true, marcada: false }
  ]);

  /** Columnas de las vistas de expedientes. */
  readonly columnasExpedientes = new SeleccionColumnas<ExpedienteResumen>('seguimiento-sanciones.expedientes', [
    { clave: 'expediente', etiqueta: 'Expediente', valor: x => x.folio },
    { clave: 'pedido', etiqueta: 'Pedido', valor: x => x.pedidoFolio },
    { clave: 'tipo', etiqueta: 'Oficio', valor: x => TIPOS_OFICIO[x.tipo] },
    { clave: 'orden', etiqueta: 'Orden de suministro', valor: x => ordenDeExpediente(x) },
    { clave: 'proveedor', etiqueta: 'Proveedor', valor: x => x.proveedor },
    { clave: 'etapa', etiqueta: 'Etapa', valor: x => etapaInfo(x.etapa).etiqueta },
    { clave: 'reporte', etiqueta: 'Fecha del oficio', valor: x => fechaTexto(x.fechaOficio) },
    { clave: 'limiteNatural', etiqueta: 'Límite (15 días naturales)', valor: x => fechaTexto(x.limiteNatural) },
    { clave: 'limiteErp', etiqueta: 'Límite ERP', valor: x => fechaTexto(x.limiteErp) },
    { clave: 'pena', etiqueta: 'Pena calculada', valor: x => x.penaCalculada, texto: x => dinero(x.penaCalculada) },
    { clave: 'montoFinal', etiqueta: 'Monto final', valor: x => x.montoFinal, texto: x => dinero(x.montoFinal) },
    { clave: 'ultimoAvance', etiqueta: 'Último avance', campos: [
      { etiqueta: 'Último avance', valor: x => fechaTexto(x.ultimaFecha) },
      { etiqueta: 'Registrado', valor: x => registroTexto(x.ultimoRegistro) },
      { etiqueta: 'Días sin avance', valor: x => x.diasEnEtapa }] },
    { clave: 'contrato', etiqueta: 'Contrato', valor: x => x.contrato, soloArchivo: true, marcada: false },
    { clave: 'oficio', etiqueta: 'Oficio de Farmacia', valor: x => x.oficioFarmacia, soloArchivo: true }
  ]);
  exportando = false;

  resumen: ResumenSeguimiento | null = null;
  vista: Vista = 'POR_REPORTAR';
  /**
   * Folio que filtra la tabla del paso ('' = sin filtro). Lo ponen «Ir a…» de la búsqueda general, la liga del correo
   * (?pedido=) y los avisos, o el texto de la «Búsqueda por etapa activa» (busqueda-general/).
   */
  busqueda = '';
  /**
   * Fechas de la «Búsqueda por etapa activa» (aaaa-mm-dd; '' = sin límite): en ① a ④ la fecha límite (requerida + 15),
   * en ⑤ la fecha del oficio de Farmacia.
   */
  desde = '';
  hasta = '';
  /** El filtro viene de la «Búsqueda por etapa activa»: sigue al cambiar de paso. Si no, es el folio de un «Ir a…». */
  filtroEtapa = false;
  @ViewChild(BusquedaGeneralComponent) private busquedaGeneral?: BusquedaGeneralComponent;
  pagina = 1;
  porPagina = 25;

  pendientes: SancionPendiente[] = [];
  /** Orden de ① y ④: por omisión, las sanciones más recientes primero (fecha límite más nueva arriba). */
  ordenPendientes: OrdenPendientes | null = 'limiteNatural';
  direccionPendientes: 'asc' | 'desc' = 'desc';
  expedientes: ExpedienteResumen[] = [];
  totalExpedientes = 0;
  /** Orden de los expedientes (lo ordena el backend: la lista viene paginada). null = fecha del oficio, reciente primero. */
  ordenExpedientes: OrdenExpedientes | null = null;
  direccionExpedientes: 'asc' | 'desc' = 'desc';

  cargando = true;
  error: string | null = null;
  aviso: Aviso | null = null;
  /** Cuántos hay en cada paso de la barra (del resumen). */
  conteos: Partial<Record<PasoSancion, number>> = {};

  /** Modales abiertos. */
  reportar: { pedidoId: number; folio: string | null; tipo: TipoOficio; orden: string | null } | null = null;
  /** Oficio en Word que se está preparando: el de pena, de una orden de suministro; el de cancelación, del pedido. */
  oficio: { pedidoId: number; folio: string | null; tipo: TipoOficio; orden: string | null } | null = null;
  expedienteAbierto: number | null = null;
  /** Pedido cuyo detalle (el mismo modal de Pedidos) se está viendo, sin salir de esta pantalla. */
  /** Pedido del ojo de la fila: el detalle de Pedidos de SICOMED, en un modal. */
  pedidoAbierto: PedidoItem | null = null;
  private readonly pedidosApi = inject(PedidosApi);
  /** Modal «Estado de la sanción» (clic en el pedido): un pedido sin reportar o un expediente. */
  estado: { pendiente: SancionPendiente | null; expedienteId: number | null } | null = null;

  /** Pedidos de la liga del correo (?pedidos=); vacío = sin ese filtro. Aplica en todas las vistas. */
  pedidosLiga: number[] = [];
  /** Tras llegar con la liga: abrir el primer paso donde está alguno de sus pedidos (o los expedientes). */
  private vistaPorLiga = false;
  /** Se llegó con ?pedido=: la vista y la búsqueda ya están puestas y la carga inicial no las cambia. */
  private vistaFijada = false;
  /** Se llegó con ?paso= (botón «Ver los oficios por emitir» del correo): la carga inicial abre ese paso. */
  private pasoLiga: PasoSancion | null = null;

  ngOnInit(): void {
    this.subs.add(this.route.queryParamMap.subscribe(params => {
      this.leerLigaCorreo(params);
      const reportar = Number(params.get('reportar'));
      const expediente = Number(params.get('expediente'));
      if (Number.isInteger(reportar) && reportar > 0) {
        const tipo: TipoOficio = params.get('tipo') === 'CANCELACION' ? 'CANCELACION' : 'ATRASO';
        this.reportar = { pedidoId: reportar, folio: params.get('folio'), tipo,
                          orden: tipo === 'ATRASO' ? params.get('orden') : null };
      }
      if (Number.isInteger(expediente) && expediente > 0) {
        this.expedienteAbierto = expediente;
      }
      this.cdr.markForCheck();
    }));
    this.cargarResumen(true);
  }

  ngOnDestroy(): void {
    this.subs.unsubscribe();
    this.listaSub?.unsubscribe();
  }

  // ---------------------------------------------------------------- Carga

  /** inicial: elige el paso donde Farmacia tiene algo que hacer (ver elegirVistaInicial). */
  cargarResumen(inicial = false): void {
    this.subs.add(this.servicio.getResumen().subscribe({
      next: r => {
        this.resumen = r;
        this.conteos = conteosDe(r);
        if (inicial) {
          this.elegirVistaInicial();
        }
        this.cdr.markForCheck();
      },
      error: (e: HttpErrorResponse) => {
        this.error = mensajeError(e, 'No fue posible consultar el seguimiento. Verifica que el backend esté disponible.');
        this.cargando = false;
        this.cdr.markForCheck();
      }
    }));
  }

  cargarLista(): void {
    this.listaSub?.unsubscribe();
    this.cargando = true;
    this.error = null;
    if (this.enOrdenes) {
      // Los pasos de órdenes (② Decidir cancelación, ③ Esperando entrega) cargan su propia lista
      this.cargando = false;
      this.cdr.markForCheck();
      return;
    }
    if (this.enPendientes) {
      this.listaSub = this.servicio.getPendientes().subscribe({
        next: lista => {
          this.pendientes = lista;
          if (this.vistaPorLiga) {
            this.vistaPorLiga = false;
            const paso = this.pasoDeLiga();
            if (paso !== this.vista) {
              this.elegir(paso);
              return;
            }
          }
          this.cargando = false;
          this.cdr.markForCheck();
        },
        error: (e: HttpErrorResponse) => this.fallo(e)
      });
    } else {
      const estancados = this.vista === 'ESTANCADOS';
      const etapa = this.etapaDeVista;
      this.listaSub = this.servicio.getExpedientes(etapa, this.busqueda, this.pagina - 1, this.porPagina, estancados,
                                                   this.desde, this.hasta, this.pedidosLiga, this.ordenExpedientes,
                                                   this.direccionExpedientes, this.concluidos).subscribe({
        next: p => {
          this.expedientes = p.contenido;
          this.totalExpedientes = p.totalElementos;
          this.cargando = false;
          this.cdr.markForCheck();
        },
        error: (e: HttpErrorResponse) => this.fallo(e)
      });
    }
  }

  /**
   * Sin liga: el primer paso donde Farmacia tiene algo que hacer (② decidir, si no ④ emitir, si no ⑤). Con liga: se
   * cargan los pendientes y se abre el primer paso donde está alguno de sus pedidos.
   */
  private elegirVistaInicial(): void {
    if (this.vistaFijada) {
      this.vistaFijada = false;
      return;
    }
    if (this.pasoLiga) {
      const paso = this.pasoLiga;
      this.pasoLiga = null;
      this.elegirPaso(paso);
      return;
    }
    this.vistaPorLiga = this.pedidosLiga.length > 0;
    const r = this.resumen;
    this.vista = this.vistaPorLiga ? 'CORRIENDO'
      : r && r.porDecidir > 0 ? 'POR_DECIDIR' : r && r.porReportar > 0 ? 'POR_REPORTAR' : 'EN_CURSO';
    this.pagina = 1;
    this.cargarLista();
  }

  // ---------------------------------------------------------------- Liga del correo de sanciones

  /**
   * ?pedido=<id> (folio o botón del correo con un pedido, «Ir a la sanción» del modal del pedido): deja la tabla como
   * si se hubiera buscado su folio a mano desde cero: en ⑤ si ya tiene expediente y si no en el paso donde está.
   * Quita el parámetro de la URL. ?pedidos=<ids> (botón del correo con varios pedidos): filtra a esos pedidos;
   * cambiarlo vuelve a elegir la vista. ?paso=<paso> (botón de oficios por emitir): abre ese paso, sin filtro.
   */
  private leerLigaCorreo(params: ParamMap): void {
    const paso = params.get('paso') as PasoSancion | null;
    if (paso && (['CORRIENDO', 'POR_DECIDIR', 'SIN_AVANCES', 'POR_REPORTAR', 'RM'] as string[]).includes(paso)) {
      this.router.navigate([], { relativeTo: this.route, queryParams: { paso: null },
                                 queryParamsHandling: 'merge', replaceUrl: true });
      if (this.resumen) {
        this.elegirPaso(paso);
      } else {
        this.pasoLiga = paso;
      }
      return;
    }
    const pedido = Number(params.get('pedido'));
    if (Number.isInteger(pedido) && pedido > 0) {
      this.buscarPedido(pedido);
      return;
    }
    const ids = [...new Set((params.get('pedidos') ?? '').split(',').map(v => Number(v.trim())))]
      .filter(n => Number.isInteger(n) && n > 0);
    if (ids.join() === this.pedidosLiga.join()) return;
    this.pedidosLiga = ids;
    if (this.resumen) this.elegirVistaInicial();
  }

  /** Busca el folio del pedido (en su expediente o entre los pendientes) y aplica la búsqueda. */
  private buscarPedido(id: number): void {
    // Si el resumen todavía no llega, su carga inicial no debe cambiar la vista que se pone aquí
    this.vistaFijada = !this.resumen;
    this.cargando = true;
    this.router.navigate([], { relativeTo: this.route, queryParams: { pedido: null, pedidos: null },
                               queryParamsHandling: 'merge', replaceUrl: true });
    const sinFolio = () => { this.vistaFijada = false; this.irALiga([id]); };
    this.subs.add(this.servicio.getExpedienteDelPedido(id).subscribe({
      next: e => {
        if (e?.pedidoFolio) {
          this.aplicarBusqueda(e.pedidoFolio, 'TODOS');
          return;
        }
        this.subs.add(this.servicio.getPendientes().subscribe({
          next: lista => {
            const p = lista.find(x => x.id === id);
            if (!p?.folio) { sinFolio(); return; }
            this.pendientes = lista;
            this.aplicarBusqueda(p.folio, this.pasoDePendiente(p), false);
          },
          error: sinFolio
        }));
      },
      error: sinFolio
    }));
  }

  /** La tabla del paso con solo ese folio. */
  private aplicarBusqueda(folio: string, vista: Vista, cargar = true): void {
    this.pedidosLiga = [];
    this.quitarFiltroEtapa();
    this.busqueda = folio;
    this.vista = vista;
    this.pagina = 1;
    if (cargar) {
      this.cargarLista();
    } else {
      this.cargando = false;
      this.cdr.markForCheck();
    }
  }

  private irALiga(pedidos: number[]): void {
    this.router.navigate([], { relativeTo: this.route, queryParams: { pedido: null, pedidos: pedidos.join(',') },
                               queryParamsHandling: 'merge', replaceUrl: true });
  }

  /** Quita el filtro de la liga del correo (la vista vuelve a elegirse al cambiar la URL). */
  quitarLiga(): void {
    this.router.navigate([], { relativeTo: this.route, queryParams: { pedidos: null }, queryParamsHandling: 'merge',
                               replaceUrl: true });
  }

  /** De los pedidos de la liga, cuántos ya tienen expediente (están en ⑤). */
  get reportadosDeLiga(): number {
    const pendientes = new Set(this.pendientes.map(p => p.id));
    return this.pedidosLiga.filter(id => !pendientes.has(id)).length;
  }

  private fallo(e: HttpErrorResponse): void {
    this.error = mensajeError(e, 'No fue posible cargar la lista.');
    this.cargando = false;
    this.cdr.markForCheck();
  }

  // ---------------------------------------------------------------- Filtros

  /** La etapa por la que se filtra la vista de expedientes (null en ①–④, «Todos» o «Estancados»). */
  get etapaElegida() {
    return this.etapas.find(e => e.codigo === this.vista) ?? null;
  }

  /** La etapa que filtra la vista de expedientes; null en las demás vistas. */
  private get etapaDeVista(): EtapaSancion | null {
    return this.etapaElegida?.codigo ?? null;
  }

  /** En curso = false, concluidas = true; null en las demás vistas. */
  private get concluidos(): boolean | null {
    return this.vista === 'CONCLUIDAS' ? true : this.vista === 'EN_CURSO' ? false : null;
  }

  /** El paso de la barra que corresponde a la vista. */
  get paso(): PasoSancion {
    return (ORDEN_PASOS as Vista[]).includes(this.vista) ? this.vista as PasoPedido : 'RM';
  }

  /** Clic en la barra de pasos: el paso completo, sin el folio de un «Ir a…» (el filtro por etapa activa sigue). */
  elegirPaso(paso: PasoSancion): void {
    if (!this.filtroEtapa) this.busqueda = '';
    this.elegir(paso === 'RM' ? 'EN_CURSO' : paso);
  }

  /** La vista activa es de expedientes (paso ⑤). */
  get enExpedientes(): boolean {
    return this.paso === 'RM';
  }

  /** La vista activa usa la lista de pedidos con sanción (① sanción corriendo o ④ emitir oficio). */
  get enPendientes(): boolean {
    return this.vista === 'CORRIENDO' || this.vista === 'POR_REPORTAR';
  }

  /** La vista activa es una lista de órdenes de suministro (② Decidir cancelación o ③ Esperando entrega). */
  get enOrdenes(): boolean {
    return this.vista === 'POR_DECIDIR' || this.vista === 'SIN_AVANCES';
  }

  /** Se decidió una orden en ②: el aviso dice a qué paso se fue, con un botón para verla ahí. */
  ordenDecidida(o: OrdenSancion): void {
    this.cargarResumen();
    const orden = o.ordenSuministro ? `La orden ${o.ordenSuministro}` : 'Los renglones sin orden de suministro';
    this.aviso = o.decision === 'CANCELAR'
      ? { texto: `${orden} del pedido ${o.folio} se canceló: va al oficio de cancelación del pedido (en cuanto no le `
                 + 'queden órdenes por decidir). Avisa la cancelación al proveedor y en el ERP.',
          ir: { vista: 'POR_REPORTAR', folio: o.folio, etiqueta: 'Ver en ④ Emitir oficio' } }
      : { texto: `${orden} del pedido ${o.folio} no se cancela: se sigue esperando la entrega.`,
          ir: { vista: 'SIN_AVANCES', folio: o.folio, etiqueta: 'Ver en ③ Esperando entrega' } };
  }

  /** Botón del aviso: el paso a donde se fue el pedido, buscando su folio. */
  irAviso(): void {
    const ir = this.aviso?.ir;
    if (!ir) return;
    this.aviso = null;
    this.aplicarBusqueda(ir.folio ?? '', ir.vista);
  }

  /** Resultado de la búsqueda general: abre su paso (o los expedientes) con la búsqueda de su folio. */
  irAResultado(ir: IrAResultado): void {
    this.aviso = null;
    this.aplicarBusqueda(ir.folio, ir.vista);
  }

  elegir(vista: Vista): void {
    this.vista = vista;
    this.pagina = 1;
    this.cargarLista();
  }

  /** «Ver todo el paso» / «Quitar filtro»: quita el folio o el filtro por etapa activa (y borra sus campos). */
  quitarBusqueda(): void {
    this.quitarFiltroEtapa();
    this.busqueda = '';
    this.pagina = 1;
    this.cargarLista();
  }

  /** «Búsqueda por etapa activa»: filtra la tabla del paso abierto; null = quitar el filtro. */
  filtrarPaso(f: FiltroPaso | null): void {
    this.busqueda = f?.busqueda ?? '';
    this.desde = f?.desde ?? '';
    this.hasta = f?.hasta ?? '';
    this.filtroEtapa = !!f;
    this.pedidosLiga = [];
    this.pagina = 1;
    this.cargarLista();
  }

  private quitarFiltroEtapa(): void {
    if (!this.filtroEtapa) return;
    this.filtroEtapa = false;
    this.desde = '';
    this.hasta = '';
    this.busquedaGeneral?.filtroQuitado();
  }

  /** El filtro aplicado, en texto: «"Zydus" · fecha límite del 01/11/2026 al 30/11/2026». */
  get textoFiltro(): string {
    const partes: string[] = [];
    if (this.busqueda) partes.push(`"${this.busqueda}"`);
    const fecha = this.enExpedientes ? 'fecha del oficio' : 'fecha límite';
    if (this.desde && this.hasta) partes.push(`${fecha} del ${fechaTexto(this.desde)} al ${fechaTexto(this.hasta)}`);
    else if (this.desde) partes.push(`${fecha} desde el ${fechaTexto(this.desde)}`);
    else if (this.hasta) partes.push(`${fecha} hasta el ${fechaTexto(this.hasta)}`);
    return partes.join(' · ');
  }

  get hayFiltro(): boolean {
    return !!(this.busqueda || this.desde || this.hasta);
  }

  cambiarPagina(pagina: number): void {
    this.pagina = pagina;
    if (this.enExpedientes) this.cargarLista();
  }

  cambiarPorPagina(tamanio: number): void {
    this.porPagina = tamanio;
    this.pagina = 1;
    if (this.enExpedientes) this.cargarLista();
  }

  get totalEnSeguimiento(): number {
    return this.resumen ? Object.values(this.resumen.porEtapa).reduce((a, b) => a + b, 0) : 0;
  }

  /**
   * Los pedidos del paso activo (① o ④), filtrados por la liga del correo, el texto y la fecha límite (en el navegador:
   * ya vienen todos).
   */
  get pendientesFiltrados(): SancionPendiente[] {
    const q = this.busqueda.toLowerCase();
    const { desde, hasta } = this;
    const liga = this.pedidosLiga;
    return this.pendientes.filter(p =>
      this.pasoDePendiente(p) === this.vista
      && (!liga.length || liga.includes(p.id))
      && (!q || [p.folio, p.proveedor, p.contrato, p.ordenSuministro].some(v => (v ?? '').toLowerCase().includes(q)))
      && (!desde || (!!p.limiteNatural && p.limiteNatural >= desde))
      && (!hasta || (!!p.limiteNatural && p.limiteNatural <= hasta)));
  }

  /** En qué paso está un oficio por emitir (ver pasoDePendiente en seguimiento-utilidades). */
  pasoDePendiente(p: SancionPendiente): PasoPedido {
    return pasoDePendiente(p);
  }

  /** Con la liga del correo: el primer paso donde está alguno de sus pedidos; si ninguno, los expedientes. */
  private pasoDeLiga(): Vista {
    const pasos = new Set(this.pendientes.filter(p => this.pedidosLiga.includes(p.id)).map(p => this.pasoDePendiente(p)));
    return ORDEN_PASOS.find(p => pasos.has(p)) ?? 'TODOS';
  }

  get paginaPendientes(): SancionPendiente[] {
    const inicio = (this.pagina - 1) * this.porPagina;
    return this.pendientesOrdenados.slice(inicio, inicio + this.porPagina);
  }

  /** Los filtrados en el orden elegido; las filas sin fecha límite van siempre al final. */
  private get pendientesOrdenados(): SancionPendiente[] {
    const campo = this.ordenPendientes;
    const lista = this.pendientesFiltrados;
    if (!campo) return lista;
    const signo = this.direccionPendientes === 'asc' ? 1 : -1;
    return [...lista].sort((a, b) => {
      const x = a[campo];
      const y = b[campo];
      if (x == null || y == null) return x == null ? (y == null ? 0 : 1) : -1;
      return (x < y ? -1 : x > y ? 1 : 0) * signo;
    });
  }

  /**
   * Clic en el encabezado: la primera vez ordena la columna (fecha: la más reciente primero; días y pena: lo mayor
   * primero) y cada clic siguiente invierte el orden. Vuelve a la primera página.
   */
  ordenarPendientes(campo: OrdenPendientes): void {
    if (this.ordenPendientes === campo) {
      this.direccionPendientes = this.direccionPendientes === 'asc' ? 'desc' : 'asc';
    } else {
      this.ordenPendientes = campo;
      this.direccionPendientes = 'desc';
    }
    this.pagina = 1;
  }

  iconoOrden(campo: OrdenPendientes): string {
    if (this.ordenPendientes !== campo) return 'bi-arrow-down-up';
    return this.direccionPendientes === 'asc' ? 'bi-caret-up-fill' : 'bi-caret-down-fill';
  }

  ariaOrden(campo: OrdenPendientes): string | null {
    if (this.ordenPendientes !== campo) return null;
    return this.direccionPendientes === 'asc' ? 'ascending' : 'descending';
  }

  /** Como en ① y ④: el primer clic ordena (lo más reciente o lo mayor primero) y el siguiente invierte. */
  ordenarExpedientes(campo: OrdenExpedientes): void {
    if (this.ordenExpedientes === campo) {
      this.direccionExpedientes = this.direccionExpedientes === 'asc' ? 'desc' : 'asc';
    } else {
      this.ordenExpedientes = campo;
      this.direccionExpedientes = 'desc';
    }
    this.pagina = 1;
    this.cargarLista();
  }

  /** Sin orden elegido, la lista va por fecha del oficio (la más reciente primero). */
  private get ordenExpedientesEfectivo(): OrdenExpedientes {
    return this.ordenExpedientes ?? 'fechaOficio';
  }

  iconoOrdenExp(campo: OrdenExpedientes): string {
    if (this.ordenExpedientesEfectivo !== campo) return 'bi-arrow-down-up';
    return this.direccionExpedientes === 'asc' ? 'bi-caret-up-fill' : 'bi-caret-down-fill';
  }

  ariaOrdenExp(campo: OrdenExpedientes): string | null {
    if (this.ordenExpedientesEfectivo !== campo) return null;
    return this.direccionExpedientes === 'asc' ? 'ascending' : 'descending';
  }

  estancado(x: ExpedienteResumen): boolean {
    return !!this.resumen && etapaInfo(x.etapa).paso < ULTIMO_PASO && x.diasEnEtapa >= this.resumen.diasAlerta;
  }

  // ---------------------------------------------------------------- Exportar

  /** La selección de columnas de la vista activa. */
  get columnas(): SeleccionColumnas<any> {
    return this.enPendientes ? this.columnasPendientes : this.columnasExpedientes;
  }

  /** Lo que cumple los filtros en la vista activa (todas las páginas), en el orden de la tabla. */
  private exportarVista(accion: (titulo: string, archivo: string, excel: Record<string, unknown>[],
                                 pdf: { encabezados: string[]; filas: string[][] }) => void): void {
    if (this.enPendientes) {
      const filas = this.pendientesOrdenados;
      const [titulo, archivo] = this.vista === 'CORRIENDO' ? ['Sanciones corriendo', 'Sanciones_corriendo']
        : ['Oficios de sanción por emitir', 'Sanciones_por_emitir'];
      accion(titulo, archivo, this.columnasPendientes.excel(filas), this.columnasPendientes.pdf(filas));
      return;
    }
    const estancados = this.vista === 'ESTANCADOS';
    const etapa = this.etapaDeVista;
    this.exportando = true;
    this.subs.add(this.servicio.getTodosLosExpedientes(etapa, this.busqueda, estancados, this.desde, this.hasta, this.pedidosLiga,
                                                       this.ordenExpedientes, this.direccionExpedientes, this.concluidos)
      .subscribe({
        next: lista => {
          const titulo = estancados ? 'Expedientes de sanción estancados'
            : etapa ? `Expedientes de sanción: ${etapaInfo(etapa).etiqueta}`
            : this.vista === 'EN_CURSO' ? 'Expedientes de sanción en curso'
            : this.vista === 'CONCLUIDAS' ? 'Expedientes de sanción concluidos' : 'Expedientes de sanción';
          accion(titulo, 'Expedientes_sancion', this.columnasExpedientes.excel(lista), this.columnasExpedientes.pdf(lista));
          this.exportando = false;
          this.cdr.markForCheck();
        },
        error: (e: HttpErrorResponse) => {
          this.error = mensajeError(e, 'No fue posible exportar los expedientes.');
          this.exportando = false;
          this.cdr.markForCheck();
        }
      }));
  }

  exportarExcel(): void {
    this.exportarVista((_titulo, archivo, excel) => this.exportacion.exportToExcel(excel, archivo));
  }

  exportarPdf(): void {
    this.exportarVista((titulo, _archivo, _excel, pdf) => this.exportacion.exportToPdf(titulo, pdf.encabezados, pdf.filas));
  }

  /** Hay algo que exportar en la vista activa. */
  get hayQueExportar(): boolean {
    if (this.enOrdenes) return false;
    return this.enPendientes ? this.pendientesFiltrados.length > 0 : this.totalExpedientes > 0;
  }

  // ---------------------------------------------------------------- Modales

  /** Clic en el número de pedido: recorrido de la sanción por etapas. En expedientes no abre el expediente. */
  verEstado(pendiente: SancionPendiente | null, expedienteId: number | null, evento?: Event): void {
    evento?.stopPropagation();
    this.estado = { pendiente, expedienteId };
  }

  desdeEstadoAExpediente(id: number): void {
    this.estado = null;
    this.abrirExpediente(id);
  }

  desdeEstadoAReportar(p: SancionPendiente): void {
    this.estado = null;
    this.abrirReporte(p);
  }

  abrirReporte(p: SancionPendiente): void {
    this.reportar = { pedidoId: p.id, folio: p.folio, tipo: p.tipo, orden: p.ordenSuministro };
  }

  abrirOficio(p: SancionPendiente): void {
    this.oficio = { pedidoId: p.id, folio: p.folio, tipo: p.tipo, orden: p.ordenSuministro };
  }

  /** Identidad de una fila de ① o ④: un oficio de pena por orden de suministro y uno de cancelación por pedido. */
  filaPendiente(_i: number, p: SancionPendiente): string {
    return p.id + '-' + p.tipo + '-' + (p.ordenSuministro ?? '');
  }

  /** El ojo de la fila: detalle del pedido. La fila abre el estado de la sanción, así que no se propaga el clic. */
  verPedido(pedidoId: number, evento?: Event): void {
    evento?.stopPropagation();
    this.subs.add(this.pedidosApi.get<PedidoItem>(String(pedidoId)).subscribe({
      next: p => { this.pedidoAbierto = p; this.cdr.markForCheck(); },
      error: (e: HttpErrorResponse) => { this.error = mensajeError(e, 'No se pudo abrir el pedido.'); this.cdr.markForCheck(); }
    }));
  }

  abrirExpediente(id: number): void {
    this.expedienteAbierto = id;
  }

  cerrarReporte(): void {
    this.reportar = null;
    this.limpiarUrl();
  }

  cerrarExpediente(): void {
    this.expedienteAbierto = null;
    this.limpiarUrl();
  }

  reportado(e: Expediente): void {
    this.reportar = null;
    this.limpiarUrl();
    const de = e.tipo === 'ATRASO' && e.ordenSuministro ? ` de la orden ${e.ordenSuministro}` : '';
    this.aviso = {
      texto: `Se emitió el oficio de ${TIPOS_OFICIO[e.tipo].toLowerCase()}${de} del pedido ${e.pedidoFolio}: se creó el expediente ${e.folio}.`,
      ir: { vista: 'EN_CURSO', folio: e.pedidoFolio, etiqueta: 'Ver en ⑤ Con Recursos Materiales' }
    };
    this.pendientes = this.pendientes.filter(p => !(p.id === e.pedidoId && p.tipo === e.tipo
      && (e.tipo === 'CANCELACION' || (p.ordenSuministro ?? '') === (e.ordenSuministro ?? ''))));
    this.cargarResumen();
    this.expedienteAbierto = e.id;
    if (this.enExpedientes) this.cargarLista();
  }

  actualizado(): void {
    this.cargarResumen();
    if (this.enExpedientes) this.cargarLista();
  }

  /** Quita de la URL lo que abre modales; el filtro de la liga (?pedidos=) se queda. */
  private limpiarUrl(): void {
    const modales = ['reportar', 'folio', 'tipo', 'orden', 'expediente', 'pedido'];
    if (modales.some(k => this.route.snapshot.queryParamMap.has(k))) {
      this.router.navigate([], { relativeTo: this.route, queryParams: Object.fromEntries(modales.map(k => [k, null])),
                                 queryParamsHandling: 'merge', replaceUrl: true });
    }
  }
}

/** La orden del expediente: cancelación = las canceladas; pena sin orden = expediente anterior de todo el pedido. */
function ordenDeExpediente(x: ExpedienteResumen): string {
  return x.tipo === 'CANCELACION' ? 'Las canceladas' : x.ordenSuministro || 'Todo el pedido';
}

/** Cuántos hay en cada paso de la barra; en ⑤, los expedientes en curso (sin los pagados o no pagados). */
function conteosDe(r: ResumenSeguimiento): Partial<Record<PasoSancion, number>> {
  const enCurso = ETAPAS.filter(e => e.paso < ULTIMO_PASO).reduce((suma, e) => suma + (r.porEtapa[e.codigo] ?? 0), 0);
  return { CORRIENDO: r.enMargen, POR_DECIDIR: r.porDecidir, SIN_AVANCES: r.sinAvances, POR_REPORTAR: r.porReportar,
           RM: enCurso };
}
