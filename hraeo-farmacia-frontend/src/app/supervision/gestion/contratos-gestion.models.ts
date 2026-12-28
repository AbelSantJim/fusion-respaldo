import { OrigenRegistro } from './proveedores-gestion.models';

/**
 * Coinciden con los records de GestionContrato.java. En SICOMED el contrato se identifica con clave =
 * empresa|proveedor|número; uno propio además tiene id (el de contrato_sistema). La medicina, con su clave.
 */
export interface ContratoGestion {
  clave: string;
  id: number | null;
  numero: string | null;
  proveedorClave: string | null;
  proveedor: string | null;
  empresa: string;
  origen: OrigenRegistro;
  observaciones: string | null;
  periodos: number;
  ejercicioMin: number | null;
  ejercicioMax: number | null;
  medicinas: number;
  importeMaximo: number;
}

export interface PartidaGestion {
  id: number | null;
  clave: string;
  descripcion: string | null;
  unidad: string | null;
  minimo: number | null;
  maximo: number | null;
  costo: number | null;
  origen: OrigenRegistro;
}

export interface PeriodoGestion {
  id: number;
  tipo: string;
  tipoMov: string;
  ejercicio: number | null;
  noProcedimiento: string | null;
  estatus: string;
  fechaEmision: string | null;
  vigenteA: string | null;
  origen: OrigenRegistro;
  folio: string | null;
  partidas: PartidaGestion[];
}

export interface DetalleContratoGestion {
  contrato: ContratoGestion;
  creadoEn: string | null;
  creadoPor: string | null;
  modificadoEn: string | null;
  modificadoPor: string | null;
  periodos: PeriodoGestion[];
}

/** Captura completa: coincide con ContratoCompleto, PeriodoCompleto y PartidaCompleta de GestionContrato.java. */
export interface PartidaCompleta {
  id: number | null; clave: string | null; unidad: string | null;
  minimo: number | null; maximo: number | null; costo: number | null;
}
export interface PeriodoCompleto {
  id: number | null; tipo: string; ejercicio: number | null; noProcedimiento: string | null; estatus: string;
  fechaEmision: string | null; vigenteA: string | null; partidas: PartidaCompleta[];
}
export interface ContratoCompleto {
  proveedorClave: string | null; numero: string; observaciones: string | null; periodos: PeriodoCompleto[];
}
export interface ProveedorOpcion { clave: string; nombre: string | null; origen: OrigenRegistro; }
export interface MedicamentoOpcion { clave: string; descripcion: string | null; unidad: string | null; }
