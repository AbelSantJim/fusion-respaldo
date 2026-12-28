import { HttpClient, HttpHeaders, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../../api-config';
import { Session } from '../../auth/session';
import {
  ContratoCompleto, ContratoGestion, DetalleContratoGestion, MedicamentoOpcion, ProveedorOpcion
} from './contratos-gestion.models';
import {
  ContratoOpcionPedido, DetallePedidoGestion, PartidaOpcionPedido, PedidoCompleto, PedidoEnCurso
} from './pedidos-gestion.models';
import { DatosProveedor, ProveedorPropio } from './proveedores-gestion.models';

/** SICOMED no agrega el token solo: cada llamada lleva el de la sesión. */
abstract class ApiGestion {
  protected readonly http = inject(HttpClient);
  private readonly session = inject(Session);

  protected get headers(): HttpHeaders {
    return new HttpHeaders({ Authorization: `Bearer ${this.session.obtenerToken()}` });
  }
}

/** /api/supervision/gestion/contratos. El backend rechaza (404/409) cualquier cambio a contratos del ERP. */
@Injectable({ providedIn: 'root' })
export class ContratosGestionService extends ApiGestion {
  private readonly url = `${API_BASE_URL}/supervision/gestion/contratos`;

  listar(busqueda: string, origen: string): Observable<ContratoGestion[]> {
    let params = new HttpParams();
    if (busqueda.trim()) params = params.set('busqueda', busqueda.trim());
    if (origen) params = params.set('origen', origen);
    return this.http.get<ContratoGestion[]>(this.url, { params, headers: this.headers });
  }

  /** clave = empresa|proveedor|número. */
  detalle(clave: string): Observable<DetalleContratoGestion> {
    return this.http.get<DetalleContratoGestion>(`${this.url}/detalle`, { params: { clave }, headers: this.headers });
  }

  proveedores(busqueda: string): Observable<ProveedorOpcion[]> {
    return this.http.get<ProveedorOpcion[]>(`${this.url}/opciones/proveedores`, { params: { busqueda }, headers: this.headers });
  }

  medicamentos(busqueda: string): Observable<MedicamentoOpcion[]> {
    return this.http.get<MedicamentoOpcion[]>(`${this.url}/opciones/medicamentos`, { params: { busqueda }, headers: this.headers });
  }

  /** Alta completa: contrato, periodos (un ejercicio cada uno) y partidas, en una sola operación. */
  crear(d: ContratoCompleto): Observable<DetalleContratoGestion> {
    return this.http.post<DetalleContratoGestion>(this.url, d, { headers: this.headers });
  }
  actualizar(id: number, d: ContratoCompleto): Observable<DetalleContratoGestion> {
    return this.http.put<DetalleContratoGestion>(`${this.url}/${id}`, d, { headers: this.headers });
  }
  baja(id: number): Observable<void> {
    return this.http.delete<void>(`${this.url}/${id}`, { headers: this.headers });
  }
}

/** /api/supervision/gestion/pedidos. Solo los pedidos propios se cambian. */
@Injectable({ providedIn: 'root' })
export class PedidosGestionService extends ApiGestion {
  private readonly url = `${API_BASE_URL}/supervision/gestion/pedidos`;

  detalle(id: number): Observable<DetallePedidoGestion> {
    return this.http.get<DetallePedidoGestion>(`${this.url}/${id}`, { headers: this.headers });
  }

  contratos(busqueda: string): Observable<ContratoOpcionPedido[]> {
    return this.http.get<ContratoOpcionPedido[]>(`${this.url}/opciones/contratos`, { params: { busqueda }, headers: this.headers });
  }

  /** pedidoId: el que se edita (su consumo no cuenta como ya pedido); 0 si es nuevo. */
  partidas(contratoClave: string, pedidoId: number): Observable<PartidaOpcionPedido[]> {
    return this.http.get<PartidaOpcionPedido[]>(`${this.url}/opciones/partidas`,
      { params: new HttpParams().set('contrato', contratoClave).set('pedido', pedidoId), headers: this.headers });
  }

  enCurso(contratoClave: string, pedidoId: number): Observable<PedidoEnCurso[]> {
    return this.http.get<PedidoEnCurso[]>(`${this.url}/opciones/en-curso`,
      { params: new HttpParams().set('contrato', contratoClave).set('pedido', pedidoId), headers: this.headers });
  }

  crear(d: PedidoCompleto): Observable<DetallePedidoGestion> {
    return this.http.post<DetallePedidoGestion>(this.url, d, { headers: this.headers });
  }
  actualizar(id: number, d: PedidoCompleto): Observable<DetallePedidoGestion> {
    return this.http.put<DetallePedidoGestion>(`${this.url}/${id}`, d, { headers: this.headers });
  }
  cancelar(id: number): Observable<DetallePedidoGestion> {
    return this.http.post<DetallePedidoGestion>(`${this.url}/${id}/cancelar`, null, { headers: this.headers });
  }
  baja(id: number): Observable<void> {
    return this.http.delete<void>(`${this.url}/${id}`, { headers: this.headers });
  }
}

/** /api/supervision/gestion/proveedores: proveedores propios. */
@Injectable({ providedIn: 'root' })
export class ProveedoresGestionService extends ApiGestion {
  private readonly url = `${API_BASE_URL}/supervision/gestion/proveedores`;

  listar(busqueda: string): Observable<ProveedorPropio[]> {
    const params: Record<string, string> = busqueda.trim() ? { busqueda: busqueda.trim() } : {};
    return this.http.get<ProveedorPropio[]>(this.url, { params, headers: this.headers });
  }
  crear(d: DatosProveedor): Observable<ProveedorPropio> {
    return this.http.post<ProveedorPropio>(this.url, d, { headers: this.headers });
  }
  actualizar(id: number, d: DatosProveedor): Observable<ProveedorPropio> {
    return this.http.put<ProveedorPropio>(`${this.url}/${id}`, d, { headers: this.headers });
  }
  baja(id: number): Observable<void> {
    return this.http.delete<void>(`${this.url}/${id}`, { headers: this.headers });
  }
}
