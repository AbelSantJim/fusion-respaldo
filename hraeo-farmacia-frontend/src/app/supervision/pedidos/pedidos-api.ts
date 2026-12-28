import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../../api-config';
import { Session } from '../../auth/session';

// Pedidos a proveedor (módulo de SIGEPA integrado a SICOMED): /api/supervision/pedidos. Las interfaces coinciden con
// los records del backend (com.example.backend.pedidos.service.ServicioPedidosProveedor y sanciones.model).

export type Semaforo = 'red' | 'yellow' | 'blue' | 'green' | 'purple' | 'gray';
export const SEMAFOROS: Semaforo[] = ['red', 'yellow', 'blue', 'green', 'purple', 'gray'];

/** Resumen de sanciones de un pedido; null en el pedido si no tiene. */
export interface ResumenSancion {
  diasAtraso: number;
  /** Sigue pendiente: los montos siguen creciendo cada día. */
  enCurso: boolean;
  totalPena: number;
  totalDeduccion: number;
  /** Días que se cobran como máximo en el contrato; el siguiente es el día de decisión. */
  diasMaximos: number;
}

/** Pedido a proveedor. id = Compra.ID de Intelisis. fechaEntrega es la fecha límite; fechaRealEntrega, la de conclusión. */
export interface PedidoItem {
  id: number; folio: string | null; proveedor: string | null; proveedorNombre: string | null; estatus: string | null;
  fechaRequerida: string | null; fechaEntrega: string | null; fechaRealEntrega: string | null; importe: number | null;
  tipoLicitacion: string | null; noProcedimiento: string | null; noContratoInterno: string | null;
  proyecto: string | null; sancion: ResumenSancion | null;
}

export interface LoteArticulo {
  lote: string | null; cantidad: number; fechaCaducidad: string | null; fechaElaboracion: string | null;
  /** Folio de la entrada (Mov + MovID). */
  entrada: string; fechaRecepcion: string | null;
}

export interface ArticuloPedido {
  articulo: string; descripcion: string | null; claveCucop: string | null; ordenSuministro: string | null;
  unidad: string | null; cantidad: number | null; costo: number | null; importe: number | null;
  cantidadRecibida: number; fechaRecepcion: string | null; lotes: LoteArticulo[];
}

export interface EntregasMes { anio: number; mes: number; totalPedidos: number; importeTotal: number; pedidos: PedidoItem[] }

export interface ProveedorOpcion { clave: string; nombre: string | null }

/** Garantía de cumplimiento del contrato (tabla Contrato de Intelisis) y la pena acumulada de todos sus pedidos. */
export interface GarantiaSancion {
  folio: string | null; tipo: string | null;
  /** Σ máximo × costo de las bolsas del contrato, sin IVA. */
  montoContrato: number | null;
  /** Capturada en Intelisis: contra la que se compara la pena. */
  montoGarantia: number | null;
  porcentajeGarantia: number; garantiaCalculada: number | null;
  /** false: la garantía de Intelisis no es el porcentaje del contrato. */
  cumpleRegla: boolean;
  penaContrato: number; pedidosConPena: number; porcentajeUsado: number | null; excedeGarantia: boolean;
  pedidos: PedidoConPena[];
}

export interface PedidoConPena { id: number; folio: string | null; fechaEntrega: string | null; diasAtraso: number; enCurso: boolean; pena: number }

export interface SancionClave {
  clave: string; descripcion: string | null; cantidad: number; costo: number; recibida: number;
  pendienteAlCorte: number; ultimaRecepcion: string | null;
  /** null: el renglón no apunta a una bolsa y no se calcula deducción. */
  montoMaximoAdjudicado: number | null; deduccionDiaria: number | null;
  diasConPena: number; diasConDeduccion: number; totalPena: number; totalDeduccion: number;
}

export interface SancionClaveDia { clave: string; cantidadPendiente: number; valorPendiente: number; pena: number; deduccion: number }

export interface SancionDia {
  numero: number; fecha: string;
  /** false en sábados, domingos y días inhábiles. */
  habil: boolean;
  clavesPendientes: number; valorNoEntregado: number; pena: number; deduccion: number;
  penaAcumulada: number; deduccionAcumulada: number; claves: SancionClaveDia[];
}

/** Sanciones de un pedido. aplica = false: no tiene; motivo dice por qué. Solo se reportan, no se aplican. */
export interface SancionPedido {
  pedidoId: number; folio: string | null; aplica: boolean; motivo: string | null;
  /** Fecha límite natural: requerida + 15 días. */
  fechaEntrega: string | null; fechaCorte: string | null; enCurso: boolean; diasAtraso: number; diasHabiles: number;
  porcentajePena: number; porcentajeDeduccion: number; totalPena: number; totalDeduccion: number;
  garantia: GarantiaSancion | null; claves: SancionClave[]; dias: SancionDia[];
  /** Fecha límite capturada en Intelisis. */
  limiteErp: string | null; diasMaximos: number;
}

type Parametros = Record<string, string | number | boolean | null | undefined>;

@Injectable({ providedIn: 'root' })
export class PedidosApi {
  private readonly http = inject(HttpClient);
  private readonly session = inject(Session);

  get<T>(ruta: string, params: Parametros = {}): Observable<T> {
    const url = `${API_BASE_URL}/supervision/pedidos${ruta ? '/' + ruta : ''}`;
    return this.http.get<T>(url, { headers: { Authorization: `Bearer ${this.session.obtenerToken()}` }, params: limpiar(params) });
  }
}

function limpiar(params: Parametros): Record<string, string> {
  const limpios: Record<string, string> = {};
  for (const [k, v] of Object.entries(params)) if (v !== null && v !== undefined && v !== '' && v !== false) limpios[k] = String(v);
  return limpios;
}
