import { OrigenRegistro } from './proveedores-gestion.models';

/**
 * Coinciden con los records de GestionPedido.java. En SICOMED el contrato viaja como clave (empresa|proveedor|número) y
 * la medicina de una bolsa como partidaId = "compraIdDeLaBolsa|clave".
 */
export interface RenglonPedidoGestion {
  id: number; partidaId: string | null; clave: string; descripcion: string | null;
  unidad: string | null; cantidad: number | null; costo: number | null; ordenSuministro: string | null; origen: OrigenRegistro;
}

export interface DetallePedidoGestion {
  id: number; origen: OrigenRegistro; folio: string | null; contratoClave: string | null; contrato: string | null;
  contratoOrigen: OrigenRegistro | null; proveedor: string | null; proveedorClave: string | null;
  noProcedimiento: string | null; estatus: string; fechaEmision: string | null; fechaRequerida: string | null;
  fechaEntrega: string | null; fechaConclusion: string | null; importe: number | null; proyecto: string | null;
  tipoLicitacion: string | null; creadoEn: string | null; creadoPor: string | null; modificadoEn: string | null;
  modificadoPor: string | null; renglones: RenglonPedidoGestion[];
}

export interface ContratoOpcionPedido {
  clave: string; numero: string; proveedor: string | null; proveedorClave: string | null; origen: OrigenRegistro;
  ejercicioMin: number | null; ejercicioMax: number | null;
}

/** Medicina de una bolsa del contrato; pedido = lo ya pedido por otros pedidos vigentes. */
export interface PartidaOpcionPedido {
  id: string; periodoId: number; periodo: string; ejercicio: number | null; noProcedimiento: string | null;
  clave: string; descripcion: string | null; unidad: string | null; minimo: number | null;
  maximo: number | null; costo: number | null; pedido: number; partida: string | null; origen: OrigenRegistro;
}

/** Pedido propio PENDIENTE del contrato: mientras exista no se puede hacer otro pedido de ese contrato. */
export interface PedidoEnCurso { id: number; folio: string | null; estatus: string; fechaEmision: string | null; }

export interface PedidoCompleto {
  contratoClave: string | null; folio: string; noProcedimiento: string | null; estatus: string;
  fechaEmision: string | null; fechaRequerida: string | null; fechaEntrega: string | null; fechaConclusion: string | null;
  proyecto: string | null; tipoLicitacion: string | null;
  renglones: { id: number | null; partidaId: string; cantidad: number; ordenSuministro: string | null }[];
}
