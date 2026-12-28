import { Injectable, inject } from '@angular/core';
import { API_BASE_URL } from '../../api-config';
import { Session } from '../../auth/session';
import { HttpClient, HttpHeaders } from '@angular/common/http';
import { EMPTY, Observable, expand, reduce } from 'rxjs';
import { Pagina } from './seguimiento.models';
import { AvanceSancion, Expediente, ExpedienteResumen } from './seguimiento.models';

/** Llamadas a /api/supervision/recursos-materiales (pantallas de Recursos Materiales, módulo de SIGEPA integrado a SICOMED). */
@Injectable({
  providedIn: 'root'
})
export class RecursosMaterialesService {
  private readonly http = inject(HttpClient);
  private readonly session = inject(Session);
  private readonly apiUrl = `${API_BASE_URL}/supervision/recursos-materiales`;

  /** SICOMED no agrega el token solo: cada llamada lleva el de la sesión. */
  private get headers(): HttpHeaders {
    return new HttpHeaders({ Authorization: `Bearer ${this.session.obtenerToken()}` });
  }

  /** concluidas = false: por confirmar; true: pagadas o no pagadas. pagina empieza en 0. */
  getExpedientes(concluidas: boolean, busqueda: string, pagina: number, tamanio: number): Observable<Pagina<ExpedienteResumen>> {
    const params: Record<string, string | number | boolean> = { concluidas, pagina, tamanio };
    if (busqueda.trim()) params['busqueda'] = busqueda.trim();
    return this.http.get<Pagina<ExpedienteResumen>>(`${this.apiUrl}/expedientes`, { params, headers: this.headers });
  }

  /** Todas las páginas (la bandeja «En proceso» las agrupa por lo que sigue). */
  getTodosLosExpedientes(concluidas: boolean, busqueda: string): Observable<ExpedienteResumen[]> {
    const TAMANIO = 100;
    const pagina = (n: number) => this.getExpedientes(concluidas, busqueda, n, TAMANIO);
    return pagina(0).pipe(
      expand(p => p.pagina + 1 < p.totalPaginas ? pagina(p.pagina + 1) : EMPTY),
      reduce((todos, p) => todos.concat(p.contenido), [] as ExpedienteResumen[])
    );
  }

  getExpediente(id: number): Observable<Expediente> {
    return this.http.get<Expediente>(`${this.apiUrl}/expedientes/${id}`, { headers: this.headers });
  }

  avanzar(id: number, avance: AvanceSancion): Observable<Expediente> {
    return this.http.post<Expediente>(`${this.apiUrl}/expedientes/${id}/avances`, avance, { headers: this.headers });
  }
}
