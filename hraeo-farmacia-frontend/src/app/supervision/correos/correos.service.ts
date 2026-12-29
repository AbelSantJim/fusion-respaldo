import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../../api-config';
import { Session } from '../../auth/session';

/** Coinciden con Notificaciones.java. */
export interface CategoriaCorreo { codigo: string; etiqueta: string; descripcion: string; }
export interface ConfiguracionCorreos {
  categorias: CategoriaCorreo[]; correoConfigurado: boolean; programados: boolean; umbralConsumo: number; faltasAviso: number;
}
export interface UsuarioCorreos {
  id: number; nombre: string; nombreUsuario: string; correo: string; rol: string; categorias: string[];
}
export interface ResultadoEnvio { elementos: number; enviados: number; errores: number; omitidos: number; mensaje: string | null; }
export interface EnvioCorreo {
  id: number; categoria: string; tipo: string; usuarioId: number; usuario: string; correo: string; fechaResumen: string;
  elementos: number; estado: string; error: string | null; solicitadoPor: string | null; enviadoEn: string;
}
export interface PaginaEnvios { contenido: EnvioCorreo[]; pagina: number; tamanio: number; totalElementos: number; totalPaginas: number; }

/** /api/usuarios/notificaciones (solo Administración). {categoria}: sanciones, consumo-contratos, rescision-contratos. */
@Injectable({ providedIn: 'root' })
export class CorreosService {
  private readonly http = inject(HttpClient);
  private readonly session = inject(Session);
  private readonly url = `${API_BASE_URL}/usuarios/notificaciones`;

  private get headers(): HttpHeaders {
    return new HttpHeaders({ Authorization: `Bearer ${this.session.obtenerToken()}` });
  }

  static ruta(codigo: string): string { return codigo.toLowerCase().replace(/_/g, '-'); }

  configuracion(): Observable<ConfiguracionCorreos> {
    return this.http.get<ConfiguracionCorreos>(`${this.url}/configuracion`, { headers: this.headers });
  }
  usuarios(): Observable<UsuarioCorreos[]> {
    return this.http.get<UsuarioCorreos[]>(`${this.url}/usuarios`, { headers: this.headers });
  }
  asignar(usuarioId: number, categorias: string[]): Observable<UsuarioCorreos> {
    return this.http.put<UsuarioCorreos>(`${this.url}/usuarios/${usuarioId}/categorias`, categorias, { headers: this.headers });
  }
  /** HTML del correo tal como saldría hoy (se pide con el token y se abre en otra pestaña). */
  vistaPrevia(codigo: string): Observable<string> {
    return this.http.get(`${this.url}/${CorreosService.ruta(codigo)}/vista-previa`, { headers: this.headers, responseType: 'text' });
  }
  prueba(codigo: string, usuarioId: number): Observable<ResultadoEnvio> {
    return this.http.post<ResultadoEnvio>(`${this.url}/${CorreosService.ruta(codigo)}/prueba`, null,
      { params: { usuarioId }, headers: this.headers });
  }
  programado(codigo: string): Observable<ResultadoEnvio> {
    return this.http.post<ResultadoEnvio>(`${this.url}/${CorreosService.ruta(codigo)}/programado`, null, { headers: this.headers });
  }
  todos(codigo: string): Observable<ResultadoEnvio> {
    return this.http.post<ResultadoEnvio>(`${this.url}/${CorreosService.ruta(codigo)}/todos`, null, { headers: this.headers });
  }
  envios(pagina: number, tamanio = 10): Observable<PaginaEnvios> {
    return this.http.get<PaginaEnvios>(`${this.url}/envios`, { params: { pagina, tamanio }, headers: this.headers });
  }
}
