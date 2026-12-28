import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../../api-config';
import { Session } from '../../auth/session';

// Contratos (módulo de SIGEPA integrado a SICOMED): /api/supervision/contratos. Las interfaces coinciden con los
// records del backend (com.example.backend.contratos.service).

export interface ContratoItem {
  numeroContrato: string; clave: string; cucop: string | null; descripcion: string | null; anioCompra: string | null;
  numeroProcedimiento: string | null; min: number | null; max: number | null; proveedor: string | null;
  proveedorClave: string | null; empresa: string | null; precioUnitario: number | null; importeMinimo: number | null;
  importeMaximo: number | null; pedido: number; recibido: number; porcentajeConsumido: number;
}

export interface BolsaContrato {
  id: number; mov: string; folio: string | null; ejercicio: number | null; noProcedimiento: string | null;
  estatus: string; fechaEmision: string | null; vigenteA: string | null; proveedorClave: string | null;
  proveedorNombre: string | null; empresa: string | null; medicinas: number; importeMinimo: number;
  importeMaximo: number; importePedido: number; importeRecibido: number;
  /** Parte de importePedido / importeRecibido que viene de pedidos de otros almacenes o de artículos que no son medicina. */
  importePedidoOtros: number; importeRecibidoOtros: number;
}

export interface MedicinaDePedido {
  clave: string; descripcion: string | null; ordenSuministro: string | null; bolsa: string; cantidad: number;
  recibido: number; ultimaRecepcion: string | null; costo: number | null;
}

export interface PedidoDeContrato {
  id: number; folio: string; estatus: string; fechaEmision: string | null; fechaRequerida: string | null;
  fechaEntrega: string | null; fechaConclusion: string | null; noProcedimiento: string | null; importe: number;
  medicinas: MedicinaDePedido[];
}

export interface CondicionSancion {
  empresa: string; proveedor: string; proveedorNombre: string | null; contrato: string; diasMaximos: number;
  diasPredeterminado: boolean; porcentajePena: number; penaPredeterminada: boolean; motivo: string | null;
  registradoPor: string | null; registradoEn: string | null;
}

export interface EdicionCondicion {
  disponible: boolean; diasPredeterminados: number; penaGeneral: number; diasMinimo: number; diasMaximo: number;
}

export interface CambioCondicion {
  empresa: string; proveedor: string; contrato: string; diasMaximos: number | null; porcentajePena: number | null;
  motivo: string;
}

export interface Periodo { id: number; tipo: string; folio: string | null; ejercicio: number | null }

export interface ResumenPeriodo {
  id: number; tipo: string; folio: string | null; numeroContrato: string | null; noProcedimiento: string | null;
  proveedor: string; proveedorNombre: string | null; ejercicio: number | null; estatus: string;
  fechaEmision: string | null; vigenteA: string | null; medicinas: number; importeMinimo: number; importeMaximo: number;
  importePedido: number; importeRecibido: number; importeEnTransito: number; porcentajeConsumido: number;
  porcentajeConsumoTotal: number; medicinasBajoMinimo: number; medicinasSinSaldo: number;
  ultimaRecepcion: string | null;
}

export interface ResumenContrato {
  numeroContrato: string; noProcedimiento: string | null; proveedor: string; proveedorNombre: string | null;
  ejercicios: number[]; periodos: Periodo[]; medicinas: number; importeMinimo: number; importeMaximo: number;
  importePedido: number; importeRecibido: number; importeEnTransito: number; porcentajeConsumido: number;
  porcentajeConsumoTotal: number; ultimaRecepcion: string | null;
}

export interface ArticuloConsumo {
  articulo: string; descripcion: string | null; claveCucop: string | null; unidad: string | null; minimo: number;
  maximo: number; costo: number; pedido: number; recibido: number; enTransito: number; disponible: number;
  porcentajeConsumido: number; porcentajeConsumoTotal?: number; cumpleMinimo: boolean; importeMaximo: number;
  importeRecibido: number; periodos?: Periodo[];
}

export interface PedidoArticulo {
  pedidoId: number; folio: string; estatus: string; fechaEmision: string | null; fechaRequerida: string | null;
  ordenSuministro: string | null; periodo: Periodo; pedido: number; recibido: number; enTransito: number;
  ultimaRecepcion: string | null;
}

export interface ProveedorOpcion { clave: string; nombre: string | null }

type Parametros = Record<string, string | number | null | undefined>;

@Injectable({ providedIn: 'root' })
export class ContratosApi {
  private readonly http = inject(HttpClient);
  private readonly session = inject(Session);

  get<T>(ruta: string, params: Parametros = {}): Observable<T> {
    return this.http.get<T>(this.url(ruta), { headers: this.encabezados(), params: limpiar(params) });
  }

  put<T>(ruta: string, cuerpo: unknown): Observable<T> {
    return this.http.put<T>(this.url(ruta), cuerpo, { headers: this.encabezados() });
  }

  private url(ruta: string): string {
    return `${API_BASE_URL}/supervision/contratos/${ruta}`;
  }

  private encabezados(): Record<string, string> {
    return { Authorization: `Bearer ${this.session.obtenerToken()}` };
  }
}

function limpiar(params: Parametros): Record<string, string> {
  const limpios: Record<string, string> = {};
  for (const [k, v] of Object.entries(params)) if (v !== null && v !== undefined && v !== '') limpios[k] = String(v);
  return limpios;
}

/** Mensaje de error del backend ({ mensaje }) o el indicado. */
export function mensajeError(e: unknown, otro: string): string {
  return (e as { error?: { mensaje?: string } })?.error?.mensaje ?? otro;
}

/** Redondea a centavos para mostrar y totalizar (TablaReporte da formato es-MX). */
export const pesos = (v: number | null | undefined): number | null =>
  v === null || v === undefined ? null : Math.round(v * 100) / 100;

export const porcentaje = (v: number | null | undefined): string =>
  v === null || v === undefined ? '—' : `${v.toLocaleString('es-MX', { minimumFractionDigits: 1, maximumFractionDigits: 1 })} %`;

export const moneda = (v: number | null | undefined): string =>
  (v ?? 0).toLocaleString('es-MX', { style: 'currency', currency: 'MXN' });
