import { Injectable, inject } from '@angular/core';
import { API_BASE_URL } from '../../api-config';
import { Session } from '../../auth/session';
import { HttpClient, HttpHeaders } from '@angular/common/http';
import { EMPTY, Observable, expand, reduce } from 'rxjs';
import {
  DecisionOrden,
  DecisionRegistrada, OrdenSancion,
  AvanceSancion,
  DatosOficio,
  EncabezadoOficio,
  EtapaSancion,
  Expediente,
  ExpedienteResumen,
  OrdenExpedientes,
  ReporteSancion,
  ResumenSeguimiento,
  SancionPendiente,
  TipoOficio
} from './seguimiento.models';
import { Pagina } from './seguimiento.models';
import { SancionPedido } from '../pedidos/pedidos-api';

/** Llamadas a /api/supervision/seguimiento (Seguimiento de sanciones, módulo de SIGEPA integrado a SICOMED). */
@Injectable({
  providedIn: 'root'
})
export class SeguimientoService {
  private readonly http = inject(HttpClient);
  private readonly session = inject(Session);
  private readonly apiUrl = `${API_BASE_URL}/supervision/seguimiento`;

  /** SICOMED no agrega el token solo: cada llamada lleva el de la sesión. */
  private get headers(): HttpHeaders {
    return new HttpHeaders({ Authorization: `Bearer ${this.session.obtenerToken()}` });
  }

  getResumen(): Observable<ResumenSeguimiento> {
    return this.http.get<ResumenSeguimiento>(`${this.apiUrl}/resumen`, { headers: this.headers });
  }

  getPendientes(): Observable<SancionPendiente[]> {
    return this.http.get<SancionPendiente[]>(`${this.apiUrl}/pendientes`, { headers: this.headers });
  }

  /** Órdenes de suministro en su día de decisión de las que no llegó nada: Farmacia decide si las cancela. */
  getOrdenesPorDecidir(): Observable<OrdenSancion[]> {
    return this.http.get<OrdenSancion[]>(`${this.apiUrl}/ordenes-por-decidir`, { headers: this.headers });
  }

  /** Órdenes que pasaron los días que se cobran sin llegar completas y no se cancelaron. */
  getOrdenesSinAvance(): Observable<OrdenSancion[]> {
    return this.http.get<OrdenSancion[]>(`${this.apiUrl}/ordenes-sin-avance`, { headers: this.headers });
  }

  /** Historial de decisiones de las órdenes del pedido (vigentes y dadas de baja). */
  getDecisiones(pedidoId: number): Observable<DecisionRegistrada[]> {
    return this.http.get<DecisionRegistrada[]>(`${this.apiUrl}/pedidos/${pedidoId}/decisiones`, { headers: this.headers });
  }

  decidir(decision: DecisionOrden): Observable<OrdenSancion> {
    return this.http.post<OrdenSancion>(`${this.apiUrl}/decisiones`, decision, { headers: this.headers });
  }

  /**
   * pagina empieza en 0. etapa null = todas. desde / hasta (aaaa-mm-dd, '' = sin límite): fecha del reporte a RM.
   * pedidos: solo los expedientes de esos pedidos (liga del correo de sanciones); vacío = todos.
   */
  /** orden null = fecha del oficio, lo más reciente primero. */
  getExpedientes(etapa: EtapaSancion | null, busqueda: string, pagina: number, tamanio: number,
                 estancados = false, desde = '', hasta = '', pedidos: number[] = [],
                 orden: OrdenExpedientes | null = null, direccion: 'asc' | 'desc' = 'desc',
                 concluidos: boolean | null = null): Observable<Pagina<ExpedienteResumen>> {
    const params: Record<string, string | number | boolean> = { pagina, tamanio };
    if (orden) { params['orden'] = orden; params['direccion'] = direccion; }
    if (concluidos != null) params['concluidos'] = concluidos;
    if (etapa) params['etapa'] = etapa;
    if (estancados) params['estancados'] = true;
    if (desde) params['desde'] = desde;
    if (hasta) params['hasta'] = hasta;
    if (busqueda.trim()) params['busqueda'] = busqueda.trim();
    if (pedidos.length) params['pedidos'] = pedidos.join(',');
    return this.http.get<Pagina<ExpedienteResumen>>(`${this.apiUrl}/expedientes`, { params, headers: this.headers });
  }

  /** Todos los expedientes que cumplen el filtro, en páginas de 100 (para exportar). */
  getTodosLosExpedientes(etapa: EtapaSancion | null, busqueda: string, estancados = false, desde = '', hasta = '',
                         pedidos: number[] = [], orden: OrdenExpedientes | null = null,
                         direccion: 'asc' | 'desc' = 'desc', concluidos: boolean | null = null): Observable<ExpedienteResumen[]> {
    const TAMANIO = 100;
    const pagina = (n: number) => this.getExpedientes(etapa, busqueda, n, TAMANIO, estancados, desde, hasta, pedidos,
                                                      orden, direccion, concluidos);
    return pagina(0).pipe(
      expand(p => p.pagina + 1 < p.totalPaginas ? pagina(p.pagina + 1) : EMPTY),
      reduce((todos, p) => todos.concat(p.contenido), [] as ExpedienteResumen[])
    );
  }

  getExpediente(id: number): Observable<Expediente> {
    return this.http.get<Expediente>(`${this.apiUrl}/expedientes/${id}`, { headers: this.headers });
  }

  /** null si todavía no se emite el oficio. Sin tipo: el de atraso o, si no tiene, el de cancelación. */
  getExpedienteDelPedido(pedidoId: number, tipo?: TipoOficio): Observable<Expediente | null> {
    const params: Record<string, string> = tipo ? { tipo } : {};
    return this.http.get<Expediente | null>(`${this.apiUrl}/pedidos/${pedidoId}`, { params, headers: this.headers });
  }

  /**
   * La sanción del oficio por emitir (lo que se congela al emitirlo): ATRASO solo de la orden indicada, sin las
   * canceladas; CANCELACION, las canceladas que todavía no salen en un oficio.
   */
  getSancion(pedidoId: number, tipo: TipoOficio = 'ATRASO', orden: string | null = null): Observable<SancionPedido> {
    const params: Record<string, string> = { tipo };
    if (orden != null) params['orden'] = orden;
    return this.http.get<SancionPedido>(`${this.apiUrl}/pedidos/${pedidoId}/sancion`, { params, headers: this.headers });
  }

  reportar(reporte: ReporteSancion): Observable<Expediente> {
    return this.http.post<Expediente>(`${this.apiUrl}/expedientes`, reporte, { headers: this.headers });
  }

  avanzar(id: number, avance: AvanceSancion): Observable<Expediente> {
    return this.http.post<Expediente>(`${this.apiUrl}/expedientes/${id}/avances`, avance, { headers: this.headers });
  }

  /**
   * Datos que la plataforma propone para el oficio del pedido (de atraso o de cancelación). expedienteId: el oficio ya
   * emitido que se vuelve a descargar (un pedido puede tener varios de cancelación).
   */
  getDatosOficio(pedidoId: number, tipo: TipoOficio = 'ATRASO', expedienteId?: number | null,
                 orden?: string | null): Observable<DatosOficio> {
    return this.http.get<DatosOficio>(`${this.apiUrl}/pedidos/${pedidoId}/oficio`,
      { params: this.paramsOficio(tipo, expedienteId, orden), headers: this.headers });
  }

  /** El oficio en Word (.docx). */
  descargarOficio(pedidoId: number, encabezado: EncabezadoOficio, tipo: TipoOficio = 'ATRASO',
                  expedienteId?: number | null, orden?: string | null): Observable<Blob> {
    return this.http.post(`${this.apiUrl}/pedidos/${pedidoId}/oficio`, encabezado,
      { responseType: 'blob', params: this.paramsOficio(tipo, expedienteId, orden), headers: this.headers });
  }

  /** El oficio de pena va por orden de suministro: sin expediente, 'orden' dice cuál. */
  private paramsOficio(tipo: TipoOficio, expedienteId?: number | null, orden?: string | null): Record<string, string> {
    const params: Record<string, string> = { tipo };
    if (expedienteId != null) params['expediente'] = String(expedienteId);
    if (orden) params['orden'] = orden;
    return params;
  }
}
