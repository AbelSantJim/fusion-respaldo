import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../../api-config';
import { Session } from '../../auth/session';
import { Pagina } from '../seguimiento/seguimiento.models';
import {
  AreaRescision, AvanceRescision, CancelacionRescision, ContratoFaltas, DocumentoRescision, EvidenciaContrato,
  NuevaRescision, Rescision, RescisionResumen, TipoDocumentoRescision
} from './rescision.models';

/**
 * Llamadas de Rescisión de contratos (módulo de SIGEPA integrado a SICOMED). Cada área tiene su propia ruta, por ahora
 * todas en Supervisión: Farmacia /supervision/rescisiones, Recursos Materiales
 * /supervision/recursos-materiales/rescisiones y Jurídico /supervision/juridico/rescisiones.
 */
@Injectable({
  providedIn: 'root'
})
export class RescisionService {
  private readonly http = inject(HttpClient);
  private readonly session = inject(Session);
  private readonly rutas: Record<AreaRescision, string> = {
    FARMACIA: `${API_BASE_URL}/supervision/rescisiones`,
    RECURSOS_MATERIALES: `${API_BASE_URL}/supervision/recursos-materiales/rescisiones`,
    JURIDICO: `${API_BASE_URL}/supervision/juridico/rescisiones`
  };

  /** SICOMED no agrega el token solo: cada llamada lleva el de la sesión. */
  private get headers(): HttpHeaders {
    return new HttpHeaders({ Authorization: `Bearer ${this.session.obtenerToken()}` });
  }

  /** Contratos con faltas, sanciones o rescisión (los de más faltas primero). pagina empieza en 0. */
  getContratos(contrato: string, proveedor: string, pagina: number, tamanio: number): Observable<Pagina<ContratoFaltas>> {
    const params: Record<string, string | number> = { pagina, tamanio };
    if (contrato.trim()) params['contrato'] = contrato.trim();
    if (proveedor.trim()) params['proveedor'] = proveedor.trim();
    return this.http.get<Pagina<ContratoFaltas>>(`${this.rutas.FARMACIA}/contratos`, { params, headers: this.headers });
  }

  /** clave = empresa|proveedor|número (ContratoFaltas.contratoClave). */
  getEvidencia(clave: string): Observable<EvidenciaContrato> {
    return this.http.get<EvidenciaContrato>(`${this.rutas.FARMACIA}/contratos/evidencia`,
      { params: { clave }, headers: this.headers });
  }

  /** Farmacia: activas = en proceso; si no, todas. */
  getRescisiones(activas: boolean, contrato: string, proveedor: string, pagina: number,
                 tamanio: number): Observable<Pagina<RescisionResumen>> {
    const params: Record<string, string | number | boolean> = { activas, pagina, tamanio };
    if (contrato.trim()) params['contrato'] = contrato.trim();
    if (proveedor.trim()) params['proveedor'] = proveedor.trim();
    return this.http.get<Pagina<RescisionResumen>>(this.rutas.FARMACIA, { params, headers: this.headers });
  }

  /** RM y Jurídico: las que ya les llegaron. concluidas = false: en proceso (todas); true: paginadas. */
  getRescisionesDe(area: AreaRescision, concluidas: boolean, busqueda: string, pagina: number,
                   tamanio: number): Observable<Pagina<RescisionResumen>> {
    const params: Record<string, string | number | boolean> = { concluidas, pagina, tamanio };
    if (busqueda.trim()) params['busqueda'] = busqueda.trim();
    return this.http.get<Pagina<RescisionResumen>>(this.rutas[area], { params, headers: this.headers });
  }

  getRescision(area: AreaRescision, id: number): Observable<Rescision> {
    return this.http.get<Rescision>(`${this.rutas[area]}/${id}`, { headers: this.headers });
  }

  iniciar(nueva: NuevaRescision): Observable<Rescision> {
    return this.http.post<Rescision>(this.rutas.FARMACIA, nueva, { headers: this.headers });
  }

  avanzar(area: AreaRescision, id: number, avance: AvanceRescision): Observable<Rescision> {
    return this.http.post<Rescision>(`${this.rutas[area]}/${id}/avances`, avance, { headers: this.headers });
  }

  cancelar(id: number, cancelacion: CancelacionRescision): Observable<Rescision> {
    return this.http.post<Rescision>(`${this.rutas.FARMACIA}/${id}/cancelacion`, cancelacion, { headers: this.headers });
  }

  /** Datos sugeridos de un documento en Word de la rescisión (Farmacia). */
  getDocumento(id: number, tipo: TipoDocumentoRescision): Observable<DocumentoRescision> {
    return this.http.get<DocumentoRescision>(`${this.rutas.FARMACIA}/${id}/documentos/${tipo}`, { headers: this.headers });
  }

  /** El documento en Word con los datos revisados. */
  descargarDocumento(id: number, documento: DocumentoRescision): Observable<Blob> {
    return this.http.post(`${this.rutas.FARMACIA}/${id}/documentos/${documento.tipo}`, documento,
      { responseType: 'blob', headers: this.headers });
  }
}
