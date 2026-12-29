/** Rescisión de contratos: deben coincidir con los records de com.example.HRAEO.rescision.model. */

export type AreaRescision = 'FARMACIA' | 'RECURSOS_MATERIALES' | 'JURIDICO';
export type EstatusRescision = 'EN_PROCESO' | 'RESCINDIDO' | 'CANCELADA';
export type EtapaRescision =
  | 'INICIADA' | 'OFICIO_FARMACIA' | 'ACTA_FARMACIA' | 'ENVIADO_RM' | 'RECIBIDO_RM' | 'ENVIADO_CONTRALORIA'
  | 'SOLICITUD_RESCISION' | 'ACTA_RM' | 'EVIDENCIA_CORREOS' | 'ENVIADO_JURIDICO' | 'RECIBIDO_JURIDICO'
  | 'ENVIADO_JURIDICO_IMSS' | 'CANCELADA';
export type TipoFalta = 'TARDE' | 'SIN_RECEPCION';
/** SIN_RESCISION o el estatus de la rescisión vigente. */
export type EstadoContrato = 'SIN_RESCISION' | 'EN_PROCESO' | 'RESCINDIDO';

export interface ContratoFaltas {
  contratoClave: string;
  contrato: string | null;
  proveedor: string;
  ordenesTarde: number;
  ordenesSinRecepcion: number;
  /** ordenesTarde + ordenesSinRecepcion (las sanciones no suman). */
  faltas: number;
  sanciones: number;
  sancionesPagadas: number;
  /** faltas ≥ 3 (rescision.faltas_aviso). */
  amerita: boolean;
  estado: EstadoContrato;
  rescisionId: number | null;
  rescisionFolio: string | null;
}

export interface OrdenFalta {
  pedidoId: number;
  pedidoFolio: string;
  ordenSuministro: string;
  tipo: TipoFalta;
  limiteNatural: string;
  cantidad: number;
  recibido: number;
  ultimaRecepcion: string | null;
  diasAtraso: number;
  cancelada: boolean;
}

export interface SancionContrato {
  expedienteId: number;
  folio: string;
  pedidoId: number;
  pedidoFolio: string;
  ordenSuministro: string | null;
  tipo: 'ATRASO' | 'DEDUCTIVA';
  etapa: string;
  etapaEtiqueta: string;
  concluida: boolean;
  oficioFarmacia: string;
  fechaOficio: string;
}

export interface EvidenciaContrato {
  contrato: ContratoFaltas;
  ordenes: OrdenFalta[];
  sanciones: SancionContrato[];
}

export interface RescisionResumen {
  id: number;
  folio: string;
  contratoClave: string;
  contrato: string | null;
  proveedor: string;
  formalizado: boolean;
  estatus: EstatusRescision;
  etapa: EtapaRescision;
  etapaEtiqueta: string;
  siguiente: EtapaRescision | null;
  siguienteEtiqueta: string | null;
  siguienteArea: AreaRescision | null;
  pasoActual: number;
  totalPasos: number;
  fechaInicio: string;
  ultimoRegistro: string | null;
  ordenesTarde: number;
  ordenesSinRecepcion: number;
  faltas: number;
  sanciones: number;
  sancionesPagadas: number;
}

export interface PasoRescision {
  numero: number;
  etapa: EtapaRescision;
  etiqueta: string;
  descripcion: string;
  area: AreaRescision;
  areaEtiqueta: string;
  pideDocumento: boolean;
  pideDestinatario: boolean;
  estado: 'HECHO' | 'ACTUAL' | 'PENDIENTE';
  fecha: string | null;
}

export interface EventoRescision {
  id: number;
  etapa: EtapaRescision;
  etapaEtiqueta: string;
  fecha: string;
  detalle: string;
  documento: string | null;
  destinatario: string | null;
  comentario: string | null;
  correccion: boolean;
  area: AreaRescision;
  nombre: string;
  oficina: string | null;
  confirmado: boolean;
  registradoPor: string;
  registradoEn: string;
}

export interface Rescision {
  resumen: RescisionResumen;
  motivo: string | null;
  fechaConclusion: string | null;
  canceladaEn: string | null;
  motivoCancelacion: string | null;
  ordenesTardeAlIniciar: number;
  ordenesSinRecepcionAlIniciar: number;
  sancionesAlIniciar: number;
  pasos: PasoRescision[];
  eventos: EventoRescision[];
  ordenes: OrdenFalta[];
}

export interface NuevaRescision {
  contratoClave: string;
  formalizado: boolean;
  fecha: string | null;
  nombre: string;
  oficina: string | null;
  motivo: string | null;
}

export interface AvanceRescision {
  etapa: EtapaRescision;
  fecha: string;
  nombre: string;
  oficina: string | null;
  confirmado: boolean;
  documento: string | null;
  destinatario: string | null;
  comentario: string | null;
}

export interface CancelacionRescision {
  nombre: string;
  oficina: string | null;
  motivo: string;
}

export const AREAS_RESCISION: Record<AreaRescision, string> = {
  FARMACIA: 'Farmacia',
  RECURSOS_MATERIALES: 'Recursos Materiales',
  JURIDICO: 'Jurídico'
};

export const ESTATUS_RESCISION: Record<EstatusRescision, { etiqueta: string; badge: string }> = {
  EN_PROCESO: { etiqueta: 'En rescisión', badge: 'badge-yellow' },
  RESCINDIDO: { etiqueta: 'Rescindido', badge: 'badge-red' },
  CANCELADA: { etiqueta: 'Cancelada', badge: 'badge-gray' }
};

/** Documentos en Word de la rescisión (sin membrete): uno por rescisión, cada uno de su paso. */
export type TipoDocumentoRescision = 'SOLICITUD' | 'ACTA' | 'ENTREGA';

export const DOCUMENTOS_RESCISION: Record<TipoDocumentoRescision, { etiqueta: string; etapa: EtapaRescision; archivo: string }> = {
  SOLICITUD: { etiqueta: 'Solicitud de rescisión', etapa: 'OFICIO_FARMACIA', archivo: 'Solicitud de rescision' },
  ACTA: { etiqueta: 'Acta circunstanciada de hechos', etapa: 'ACTA_FARMACIA', archivo: 'Acta circunstanciada' },
  ENTREGA: { etiqueta: 'Oficio de entrega a RM', etapa: 'ENVIADO_RM', archivo: 'Oficio de entrega a RM' }
};

export interface FirmaDocumento {
  nombre: string;
  cargo: string;
}

export interface RenglonSolicitud {
  pedido: string;
  ordenSuministro: string;
  clave: string;
  descripcion: string;
  cantidadSolicitada: number;
  fechaLimite: string | null;
  importe: number;
  cantidadRecibida: number;
  fechaEnvio: string | null;
}

/** Cada tipo usa solo sus campos; los demás llegan en null. renglones, claves y avisos son de solo lectura. */
export interface DocumentoRescision {
  tipo: TipoDocumentoRescision;
  numero: string | null;
  fecha: string;
  lugar: string | null;
  asunto: string | null;
  destinatarioNombre: string | null;
  destinatarioCargo: string | null;
  saludo: string | null;
  contrato: string;
  proveedor: string;
  procedimiento: string | null;
  descripcionContrato: string | null;
  vigencia: string | null;
  correoRm: string | null;
  correosProveedor: string | null;
  ciudad: string | null;
  instalaciones: string | null;
  domicilio: string | null;
  horaInicio: string | null;
  horaFin: string | null;
  oficioSolicitud: string | null;
  firmas: FirmaDocumento[];
  ccp: string | null;
  renglones: RenglonSolicitud[];
  claves: string[];
  avisos: string[];
}
