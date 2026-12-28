import { ChangeDetectorRef, Component, EventEmitter, Input, OnDestroy, Output, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { Subscription, forkJoin } from 'rxjs';
import { SeguimientoService } from '../seguimiento.service';
import {
  ExpedienteResumen,
  OrdenSancion,
  SancionPendiente,
  TIPOS_OFICIO,
  etapaInfo,
  situacionOrden
} from '../seguimiento.models';
import { PASOS, PasoSancion } from '../pasos-sancion/pasos-sancion.component';
import { fechaTexto, mensajeError, pasoDePendiente } from '../seguimiento-utilidades';
import { CampoFechaComponent } from '../comun/campo-fecha/campo-fecha.component';

/** A dónde lleva un resultado: el paso donde está, con la búsqueda de su folio. En ⑤, todos los expedientes. */
export interface IrAResultado {
  folio: string;
  vista: 'CORRIENDO' | 'POR_DECIDIR' | 'SIN_AVANCES' | 'POR_REPORTAR' | 'TODOS';
}

/** Un oficio u orden de suministro que coincide con la búsqueda, con el paso donde está. */
interface Resultado {
  paso: PasoSancion;
  pedidoId: number;
  folio: string;
  oficio: string;
  orden: string;
  proveedor: string | null;
  /** Situación de la orden o etapa del expediente. */
  detalle: string;
  /** Clase del distintivo de la etapa (solo expedientes). */
  badge: string | null;
  vista: IrAResultado['vista'];
}

/**
 * Filtro de la tabla del paso abierto (modo «Búsqueda por etapa activa»). Fechas en aaaa-mm-dd ('' = sin ese límite):
 * en ① a ④ acotan la fecha límite (requerida + 15); en ⑤, la fecha del oficio de Farmacia.
 */
export interface FiltroPaso {
  busqueda: string;
  desde: string;
  hasta: string;
}

/** GENERAL: resultados de los cinco pasos. ETAPA: filtra la tabla del paso abierto (para sacar el reporte de un paso). */
export type ModoBusqueda = 'GENERAL' | 'ETAPA';

const NUMEROS = ['①', '②', '③', '④', '⑤'];

/** Criterios de la búsqueda: texto (en minúsculas) y fecha límite natural en aaaa-mm-dd; '' = sin ese criterio. */
interface Criterios {
  q: string;
  desde: string;
  hasta: string;
}

/**
 * Búsqueda general de Seguimiento de sanciones (la única de la pantalla): busca por texto (folio, proveedor, contrato u
 * orden de suministro; en los expedientes también el número de oficio) y por fecha límite (requerida + 15) en los cinco
 * pasos a la vez, sin importar el paso abierto. Basta con el texto o con alguna fecha. Cada
 * resultado dice en qué paso está y lleva ahí. Un pedido puede estar en varios pasos: uno por orden de suministro.
 * Ordenado del pedido más reciente al más antiguo y, dentro de cada pedido, por paso.
 *
 * Con «Búsqueda por etapa activa» los mismos campos filtran la tabla del paso abierto (filtrarPaso), para exportar el
 * reporte de un paso por fechas. El filtro sigue al cambiar de paso, hasta Limpiar o volver a la búsqueda general.
 */
@Component({
  selector: 'app-busqueda-general',
  standalone: true,
  imports: [CommonModule, FormsModule, CampoFechaComponent],
  templateUrl: './busqueda-general.component.html',
  styleUrl: './busqueda-general.component.scss'
})
export class BusquedaGeneralComponent implements OnDestroy {
  private readonly servicio = inject(SeguimientoService);
  private readonly cdr = inject(ChangeDetectorRef);
  private sub?: Subscription;

  /** Paso abierto en la pantalla: en ⑤ las fechas del modo por etapa son las del oficio. */
  @Input() paso: PasoSancion = 'POR_REPORTAR';
  @Output() ir = new EventEmitter<IrAResultado>();
  @Output() verPedido = new EventEmitter<number>();
  /** Modo por etapa: el filtro de la tabla del paso; null = quitarlo. */
  @Output() filtrarPaso = new EventEmitter<FiltroPaso | null>();

  modo: ModoBusqueda = 'GENERAL';
  /** El filtro de la etapa activa está aplicado (para quitarlo al limpiar o cambiar de modo). */
  private filtroAplicado = false;
  texto = '';
  desde = '';
  hasta = '';
  /** Lo buscado, en texto; null = sin resultados que mostrar. */
  buscado: string | null = null;
  resultados: Resultado[] = [];
  buscando = false;
  error: string | null = null;

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
  }

  get hayCriterio(): boolean {
    return !!(this.texto.trim() || this.desde || this.hasta);
  }

  /** Qué fecha acotan Desde / Hasta. */
  get etiquetaFecha(): string {
    return this.modo === 'ETAPA' && this.paso === 'RM' ? 'Fecha del oficio de Farmacia' : 'Fecha límite (requerida + 15)';
  }

  /** Al cambiar de modo se quita lo del otro y, si hay algo escrito, se busca de nuevo en el modo elegido. */
  cambiarModo(modo: ModoBusqueda): void {
    if (modo === this.modo) return;
    this.modo = modo;
    this.limpiarResultados();
    this.quitarFiltroPaso();
    if (this.hayCriterio) this.buscar();
  }

  buscar(): void {
    if (!this.hayCriterio) return;
    const q = this.texto.trim();
    let [desde, hasta] = [this.desde || '', this.hasta || ''];
    if (desde && hasta && desde > hasta) [desde, hasta] = [hasta, desde];
    if (this.modo === 'ETAPA') {
      this.filtroAplicado = true;
      this.filtrarPaso.emit({ busqueda: q, desde, hasta });
      return;
    }
    this.sub?.unsubscribe();
    this.buscando = true;
    this.error = null;
    this.sub = forkJoin({
      pendientes: this.servicio.getPendientes(),
      porDecidir: this.servicio.getOrdenesPorDecidir(),
      sinAvance: this.servicio.getOrdenesSinAvance(),
      // El texto lo filtra el backend (también busca en los números de oficio); la fecha límite, aquí
      expedientes: this.servicio.getTodosLosExpedientes(null, q)
    }).subscribe({
      next: r => {
        this.resultados = juntar({ q: q.toLowerCase(), desde, hasta }, r.pendientes, r.porDecidir, r.sinAvance,
                                 r.expedientes);
        this.buscado = descripcion(q, desde, hasta);
        this.buscando = false;
        this.cdr.markForCheck();
      },
      error: (e: HttpErrorResponse) => {
        this.error = mensajeError(e, 'No fue posible buscar en los pasos de la sanción.');
        this.buscando = false;
        this.cdr.markForCheck();
      }
    });
  }

  /** Limpiar: borra los campos, los resultados y, en el modo por etapa, el filtro de la tabla. */
  cerrar(): void {
    this.texto = '';
    this.desde = '';
    this.hasta = '';
    this.limpiarResultados();
    this.quitarFiltroPaso();
  }

  /** Cerrar los resultados de la búsqueda general sin borrar lo escrito. */
  limpiarResultados(): void {
    this.sub?.unsubscribe();
    this.buscado = null;
    this.resultados = [];
    this.buscando = false;
    this.error = null;
  }

  /** La pantalla quitó el filtro de la etapa (su «Quitar filtro»): se borran también los campos. */
  filtroQuitado(): void {
    this.filtroAplicado = false;
    this.texto = '';
    this.desde = '';
    this.hasta = '';
  }

  private quitarFiltroPaso(): void {
    if (!this.filtroAplicado) return;
    this.filtroAplicado = false;
    this.filtrarPaso.emit(null);
  }

  irA(r: Resultado): void {
    this.ir.emit({ folio: r.folio, vista: r.vista });
  }

  numero(paso: PasoSancion): string {
    return NUMEROS[PASOS.findIndex(p => p.clave === paso)];
  }

  titulo(paso: PasoSancion): string {
    return PASOS.find(p => p.clave === paso)!.titulo;
  }

  /** Cuántos pedidos distintos salieron. */
  get pedidos(): number {
    return new Set(this.resultados.map(r => r.pedidoId)).size;
  }

  fila(_i: number, r: Resultado): string {
    return `${r.paso}-${r.pedidoId}-${r.oficio}-${r.orden}`;
  }
}

/**
 * Lo que coincide en cada paso, con los mismos datos que muestra ese paso: ① y ④ de los pendientes, ② y ③ de sus
 * listas de órdenes y ⑤ de los expedientes (ya filtrados por el backend). Ordenado por pedido y luego por paso.
 */
function juntar(c: Criterios, pendientes: SancionPendiente[], porDecidir: OrdenSancion[], sinAvance: OrdenSancion[],
                expedientes: ExpedienteResumen[]): Resultado[] {
  const enFechas = (limite: string | null) => (!c.desde || (!!limite && limite >= c.desde))
    && (!c.hasta || (!!limite && limite <= c.hasta));
  const coincide = (limite: string | null, ...v: (string | null | undefined)[]) => enFechas(limite)
    && (!c.q || v.some(x => (x ?? '').toLowerCase().includes(c.q)));
  const lista: Resultado[] = [];
  for (const p of pendientes) {
    const paso = pasoDePendiente(p);
    // Los de ② y ③ salen de sus listas de órdenes, como en esos pasos
    if ((paso !== 'CORRIENDO' && paso !== 'POR_REPORTAR') || !p.folio
        || !coincide(p.limiteNatural, p.folio, p.proveedor, p.contrato, p.ordenSuministro)) continue;
    lista.push({ paso, pedidoId: p.id, folio: p.folio, oficio: TIPOS_OFICIO[p.tipo],
                 orden: p.tipo === 'CANCELACION' ? 'Las canceladas' : p.ordenSuministro || 'Sin orden',
                 proveedor: p.proveedor, detalle: paso === 'CORRIENDO' ? 'La sanción sigue corriendo' : 'Listo para emitir',
                 badge: null, vista: paso });
  }
  const ordenes = (paso: 'POR_DECIDIR' | 'SIN_AVANCES', os: OrdenSancion[]) => {
    for (const o of os) {
      if (!o.folio || !coincide(o.limiteNatural, o.folio, o.ordenSuministro, o.proveedor, o.contrato)) continue;
      lista.push({ paso, pedidoId: o.pedidoId, folio: o.folio, oficio: 'Orden de suministro',
                   orden: o.ordenSuministro || 'Sin orden', proveedor: o.proveedor, detalle: situacionOrden(o),
                   badge: null, vista: paso });
    }
  };
  ordenes('POR_DECIDIR', porDecidir);
  ordenes('SIN_AVANCES', sinAvance);
  for (const x of expedientes) {
    if (!x.pedidoFolio || !enFechas(x.limiteNatural)) continue;
    const etapa = etapaInfo(x.etapa);
    lista.push({ paso: 'RM', pedidoId: x.pedidoId, folio: x.pedidoFolio, oficio: `${TIPOS_OFICIO[x.tipo]} · ${x.folio}`,
                 orden: x.tipo === 'CANCELACION' ? 'Las canceladas' : x.ordenSuministro || 'Todo el pedido',
                 proveedor: x.proveedor, detalle: etapa.etiqueta, badge: etapa.badge, vista: 'TODOS' });
  }
  const orden = PASOS.map(p => p.clave);
  // Como en las demás listas de la pantalla: el pedido más reciente primero
  return lista.sort((a, b) => b.folio.localeCompare(a.folio, 'es', { numeric: true })
    || orden.indexOf(a.paso) - orden.indexOf(b.paso));
}

/** Lo buscado, para el encabezado de los resultados: «"7313" · límite del 01/11/2026 al 30/11/2026». */
function descripcion(q: string, desde: string, hasta: string): string {
  const partes: string[] = [];
  if (q) partes.push(`"${q}"`);
  if (desde && hasta) partes.push(`límite del ${fechaTexto(desde)} al ${fechaTexto(hasta)}`);
  else if (desde) partes.push(`límite desde el ${fechaTexto(desde)}`);
  else if (hasta) partes.push(`límite hasta el ${fechaTexto(hasta)}`);
  return partes.join(' · ');
}
