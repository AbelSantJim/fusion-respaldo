/** Deben coincidir con los records de com.example.backend.seguimiento.model y sanciones.model (SICOMED). */

export type EtapaSancion = 'OFICIO_EMITIDO' | 'ENVIADO_RM' | 'RECIBIDO_RM' | 'OFICIO_RM' | 'NOTIFICADA' | 'PAGADA' | 'NO_PAGADA';
export type MedioReporte = 'CORREO' | 'FISICO';
export type AreaSancion = 'FARMACIA' | 'RECURSOS_MATERIALES' | 'RECURSOS_FINANCIEROS';
export type FormaPago = 'DEPOSITO' | 'DESCUENTO_FACTURA';
/**
 * Oficio de Farmacia (28/12/2026, revisado el 30/12/2026): pena (ATRASO: la pena convencional de una orden, solo de lo
 * que llegó tarde) o deductiva (el % de lo que faltaba de las órdenes decididas del pedido, canceladas o con prórroga).
 */
export type TipoOficio = 'ATRASO' | 'DEDUCTIVA';

export const TIPOS_OFICIO: Record<TipoOficio, string> = {
  ATRASO: 'Pena',
  DEDUCTIVA: 'Deductiva'
};

/**
 * Último paso: PAGADA / NO_PAGADA, lo confirma Recursos Financieros. Del 3 al 5 los confirma Recursos Materiales.
 * Solo PAGADA cierra el expediente: NO_PAGADA es una obligación pendiente y se marca pagada cuando el proveedor pague.
 */
export const ULTIMO_PASO = 6;
export const PRIMER_PASO_RM = 3;

/** Etiqueta, paso (1–6) y color de insignia de cada etapa, en orden. */
export const ETAPAS: { codigo: EtapaSancion; etiqueta: string; paso: number; badge: string }[] = [
  { codigo: 'OFICIO_EMITIDO', etiqueta: 'Oficio emitido', paso: 1, badge: 'badge-gray' },
  { codigo: 'ENVIADO_RM', etiqueta: 'Enviado a RM', paso: 2, badge: 'badge-blue' },
  { codigo: 'RECIBIDO_RM', etiqueta: 'Recibido por RM', paso: 3, badge: 'badge-blue' },
  { codigo: 'OFICIO_RM', etiqueta: 'Oficio de RM elaborado', paso: 4, badge: 'badge-purple' },
  { codigo: 'NOTIFICADA', etiqueta: 'Notificada al proveedor', paso: 5, badge: 'badge-yellow' },
  { codigo: 'PAGADA', etiqueta: 'Pagada', paso: 6, badge: 'badge-green' },
  { codigo: 'NO_PAGADA', etiqueta: 'Obligación pendiente', paso: 6, badge: 'badge-red' }
];

export const AREAS: Record<AreaSancion, string> = {
  FARMACIA: 'Farmacia',
  RECURSOS_MATERIALES: 'Recursos Materiales',
  RECURSOS_FINANCIEROS: 'Recursos Financieros'
};

export const FORMAS_PAGO: Record<FormaPago, string> = {
  DEPOSITO: 'Depósito',
  DESCUENTO_FACTURA: 'Descontado de factura'
};

export function etapaInfo(codigo: EtapaSancion) {
  return ETAPAS.find(e => e.codigo === codigo)!;
}

export interface ResumenSeguimiento {
  porReportar: number;
  porEtapa: Record<EtapaSancion, number>;
  estancados: number;
  diasAlerta: number;
  /** Bandeja "¿Qué sigue?": una línea por etapa abierta. */
  pendientes: PendienteEtapa[];
  /** Días de atraso del pedido sin reportar más atrasado. */
  porReportarDiasMax: number;
  /** Oficios de atraso de pedidos que todavía no llegan, dentro de los días que se cobran. */
  enMargen: number;
  /** Órdenes en su día de decisión (o después) que no llegaron completas y nadie ha decidido. */
  porDecidir: number;
  /** Órdenes que se decidió esperar hasta una fecha que todavía no pasa. */
  enProrroga: number;
}

/** Orden de suministro con sanción (OrdenSancion del backend). */
export interface OrdenSancion {
  pedidoId: number;
  folio: string | null;
  /** '' si los renglones no la tienen capturada. */
  ordenSuministro: string;
  proveedor: string | null;
  contrato: string | null;
  fechaRequerida: string | null;
  /** Fecha requerida + 15 días naturales: la que cuenta. */
  limiteNatural: string;
  /** Fecha límite capturada en el ERP (informativa). */
  limiteErp: string | null;
  /** Días desde el límite natural (sin tope). */
  dia: number;
  /** Días que se cobran (1 al tope). */
  diasSancion: number;
  /** Días que se cobran como máximo (4 si el contrato no tiene otro); el día de decisión es el siguiente. */
  diasMaximos: number;
  situacion: 'ENTREGADA_TARDE' | 'SIN_ENTREGAR' | 'ENTREGA_INCOMPLETA';
  pena: number;
  /** SANCIONAR = esperarla hasta esperarHasta (prórroga); null = nadie ha decidido. */
  decision: 'SANCIONAR' | 'CANCELAR' | null;
  /** Con SANCIONAR, hasta qué fecha se espera la orden; en la que excedió la prórroga, el día en que terminó. */
  esperarHasta: string | null;
  /** Con CANCELAR: la canceló Farmacia o se acabó su prórroga sin que llegara completa. */
  tipoCancelacion: TipoCancelacion | null;
}

export type TipoCancelacion = 'FARMACIA' | 'EXCEDIO_PRORROGA';

/** Categoría de la orden que se canceló sola al acabarse su prórroga (30/12/2026). */
export const TEXTO_EXCEDIO_PRORROGA = 'Excedió la prórroga de tiempo adicional';

/** Días de prórroga que se sugieren al esperar una orden; Farmacia elige la fecha final. */
export const DIAS_PRORROGA_SUGERIDOS = 45;

export function situacionOrden(o: OrdenSancion): string {
  return SITUACION_ORDEN[o.situacion];
}

/** Fecha con la que se calculó la orden (límite natural + día). */
function hoyDeLaOrden(o: OrdenSancion): string {
  const d = new Date(o.limiteNatural + 'T00:00:00');
  d.setDate(d.getDate() + o.dia);
  return d.toISOString().slice(0, 10);
}

/** Monto que calculó Farmacia: la pena en el oficio de pena y la deducción en el de deductiva.
 * En ExpedienteResumen el backend ya manda en penaCalculada el monto que corresponde al tipo. */
export function montoCalculado(e: { tipo: TipoOficio; penaCalculada: number; deduccionCalculada?: number }): number {
  return e.tipo === 'DEDUCTIVA' && e.deduccionCalculada != null ? e.deduccionCalculada : e.penaCalculada;
}

/** Se acabó su prórroga sin que llegara completa: quedó cancelada («Excedió la prórroga de tiempo adicional»). */
export function excedioProrroga(o: { decision: string | null; tipoCancelacion: TipoCancelacion | null }): boolean {
  return o.decision === 'CANCELAR' && o.tipoCancelacion === 'EXCEDIO_PRORROGA';
}

/** Días que faltan para que venza la prórroga (0 = vence hoy). */
export function diasParaVencer(o: OrdenSancion): number | null {
  if (!o.esperarHasta) return null;
  const hoy = new Date(hoyDeLaOrden(o) + 'T00:00:00').getTime();
  const hasta = new Date(o.esperarHasta + 'T00:00:00').getTime();
  return Math.round((hasta - hoy) / 86400000);
}

/**
 * Una decisión registrada sobre una orden (DecisionRegistrada del backend), vigente o dada de baja. Si una orden con
 * prórroga se cancela o se le cambia la fecha, la espera anterior queda con bajaEn y la nueva es la vigente.
 */
export interface DecisionRegistrada {
  ordenSuministro: string;
  decision: 'SANCIONAR' | 'CANCELAR';
  fechaDecision: string;
  diasSancion: number;
  comentario: string | null;
  registradoPor: string;
  registradoEn: string;
  /** null = vigente. */
  bajaEn: string | null;
  bajaPor: string | null;
  /** Oficio de deductiva que la incluye; null si todavía no se emite. */
  expedienteId: number | null;
  /** Con SANCIONAR, hasta qué fecha se esperaba. */
  esperarHasta: string | null;
  /** Con CANCELAR: FARMACIA o EXCEDIO_PRORROGA (la registró la plataforma). */
  tipoCancelacion: TipoCancelacion | null;
}

/** SANCIONAR = esperar la orden hasta esperarHasta (prórroga); CANCELAR = ya no se recibe lo que falta. */
export interface DecisionOrden {
  pedidoId: number;
  ordenSuministro: string;
  decision: 'SANCIONAR' | 'CANCELAR';
  comentario: string | null;
  /** Obligatoria con SANCIONAR: posterior a hoy, a lo más un año. */
  esperarHasta: string | null;
}

export const SITUACION_ORDEN: Record<OrdenSancion['situacion'], string> = {
  ENTREGADA_TARDE: 'Entregada tarde',
  SIN_ENTREGAR: 'Sin entregar',
  ENTREGA_INCOMPLETA: 'Entrega incompleta'
};

export interface PendienteEtapa {
  etapa: EtapaSancion;
  cantidad: number;
  /** Días sin avance del expediente que más espera en esta etapa. */
  diasMasAntiguo: number;
}


/**
 * Oficio por emitir (SancionVigente del backend): el de pena, uno por orden de suministro (solo la pena); el de
 * deductiva, uno por pedido con lo que faltaba de sus órdenes decididas (solo la deducción).
 */
export interface SancionPendiente {
  id: number;
  folio: string | null;
  estado: 'SIGUE_ATRASADO' | 'ENTREGADO_CON_ATRASO' | 'CERRADO_INCOMPLETO' | 'ORDENES_DECIDIDAS'
    | 'ORDEN_CANCELADA' | 'EN_PRORROGA' | 'EXCEDIO_PRORROGA';
  fechaCorte: string;
  ordenesSuministro: string | null;
  proveedor: string | null;
  contrato: string | null;
  /** Fecha límite del ERP (informativa). */
  fechaEntrega: string;
  diasAtraso: number;
  pena: number;
  deduccion: number;
  /** Fecha requerida + 15 días naturales: desde aquí cuenta la sanción. */
  limiteNatural: string;
  /** Órdenes de suministro en su día de decisión de las que no llegó nada, sin decisión: bloquean los oficios. */
  ordenesPorDecidir: number;
  /** Días que se cobran como máximo (4 si el contrato no tiene otro); el día de decisión es el siguiente. */
  diasMaximos: number;
  tipo: TipoOficio;
  /**
   * Ya se puede emitir. Pena: algo llegó tarde y la orden ya se cerró (llegó completa, se canceló o se acabó la
   * prórroga). Deductiva: el pedido no tiene órdenes por decidir.
   */
  listo: boolean;
  /** Órdenes con prórroga vigente (en el de pena, 1 si la suya la tiene). */
  ordenesEnProrroga: number;
  ordenesCanceladas: number;
  /** Orden de suministro del oficio de pena; null en el de deductiva (va por pedido). */
  ordenSuministro: string | null;
  /** Días reales de atraso (los que reporta el oficio); se cobran como máximo diasMaximos. */
  diasRetraso: number;
}

export interface ExpedienteResumen {
  id: number;
  folio: string;
  pedidoId: number;
  pedidoFolio: string | null;
  proveedor: string | null;
  contrato: string | null;
  etapa: EtapaSancion;
  penaCalculada: number;
  montoFinal: number | null;
  oficioFarmacia: string;
  /** Fecha del oficio de Farmacia (paso 1). */
  fechaOficio: string;
  ultimaFecha: string | null;
  /** Fecha y hora en que se registró el último avance. */
  ultimoRegistro: string | null;
  diasEnEtapa: number;
  tipo: TipoOficio;
  /** Fecha requerida + 15 días naturales. */
  limiteNatural: string | null;
  /** Fecha límite capturada en el ERP (informativa). */
  limiteErp: string | null;
  /** Orden de suministro del oficio de pena (null: deductiva o expediente anterior que cubre todo el pedido). */
  ordenSuministro: string | null;
}

/** Columnas por las que se ordena el listado de expedientes (OrdenExpedientes.java). */
export type OrdenExpedientes = 'fechaOficio' | 'limiteNatural' | 'limiteErp' | 'ultimoAvance' | 'pena' | 'montoFinal';

export interface EventoSancion {
  id: number;
  etapa: EtapaSancion;
  /** Cuándo ocurrió (la captura la persona). */
  fecha: string;
  detalle: string;
  /** Observaciones. */
  comentario: string | null;
  correccion: boolean;
  /** Quién lo movió. */
  area: AreaSancion;
  nombre: string | null;
  oficina: string | null;
  /** Marcó «confirmo que la información es correcta». */
  confirmado: boolean;
  /** Usuario de la plataforma ("plataforma" mientras no haya inicio de sesión). */
  registradoPor: string;
  /** Fecha y hora del servidor en que se registró. */
  registradoEn: string;
}

/** Cálculo de la plataforma por clave, congelado al emitir el oficio. */
export interface ClaveExpediente {
  clave: string;
  descripcion: string | null;
  cantidad: number;
  costo: number;
  recibida: number;
  pendiente: number;
  diasPena: number;
  pena: number;
  deduccion: number;
}

export interface Expediente {
  id: number;
  folio: string;
  pedidoId: number;
  pedidoFolio: string | null;
  proveedor: string | null;
  contrato: string | null;
  fechaEntrega: string | null;
  etapa: EtapaSancion;
  fechaCorte: string;
  diasAtraso: number;
  penaCalculada: number;
  deduccionCalculada: number;
  // 1. Oficio de Farmacia
  oficioFarmacia: string;
  fechaOficioFarmacia: string;
  // 2. Envío a RM
  fechaReporte: string | null;
  reportadoA: string | null;
  medioReporte: MedioReporte | null;
  correoReporte: string | null;
  // 3. Recepción en RM
  fechaRecepcionRm: string | null;
  // 4. Oficio de RM
  oficioRm: string | null;
  fechaOficioRm: string | null;
  montoFinal: number | null;
  // 5. Notificación al proveedor
  fechaNotificacion: string | null;
  datosDepositoEnviados: boolean | null;
  // 6. Resolución
  fechaResolucion: string | null;
  formaPago: FormaPago | null;
  montoPagado: number | null;
  referenciaPago: string | null;
  cuentaDeposito: string | null;
  bancoReceptor: string | null;
  facturaDescuento: string | null;
  motivoNoPago: string | null;
  claves: ClaveExpediente[];
  /** false: expediente anterior al 11/12/2026; el desglose se calculó al momento. */
  desgloseCongelado: boolean;
  eventos: EventoSancion[];
  tipo: TipoOficio;
  /** Orden de suministro del oficio de pena (null: deductiva o expediente anterior que cubre todo el pedido). */
  ordenSuministro: string | null;
}

/** Paso 1: Farmacia emite el oficio (crea el expediente). */
export interface ReporteSancion {
  pedidoId: number;
  oficio: string;
  fecha: string;
  nombre: string;
  oficina: string | null;
  comentario: string | null;
  tipo: TipoOficio;
  /** Orden de suministro del oficio de pena (uno por orden); no aplica en el de deductiva. */
  ordenSuministro?: string | null;
}

export interface AvanceSancion {
  etapa: EtapaSancion;
  fecha: string;
  nombre: string;
  oficina?: string | null;
  confirmado?: boolean;
  /** Observaciones. */
  comentario?: string | null;
  oficio?: string | null;
  reportadoA?: string | null;
  medio?: MedioReporte | null;
  correo?: string | null;
  montoFinal?: number | null;
  datosDeposito?: boolean | null;
  formaPago?: FormaPago | null;
  montoPagado?: number | null;
  referencia?: string | null;
  cuenta?: string | null;
  banco?: string | null;
  factura?: string | null;
  motivo?: string | null;
}

/** Textos del oficio de sanción que no salen del pedido (coincide con EncabezadoOficio.java). */
export interface EncabezadoOficio {
  numero: string;
  fecha: string;
  lugar: string;
  asunto: string;
  destinatarioNombre: string;
  /** Un renglón por línea. */
  destinatarioCargo: string;
  firmanteNombre: string;
  firmanteCargo: string;
  /** Un renglón por línea. */
  ccp: string;
  elaboro: string;
  /** Lo que se solicita (p. ej. «PENA CONVENCIONAL Y RESCISIÓN DE CONTRATO»); vacío = «pena convencional». */
  solicitud: string;
  /** Párrafo después de la tabla (en la deductiva, la línea de captura); vacío = ninguno. */
  parrafo: string;
  /** Fecha de entrega que capturó Farmacia por renglón (null = la del ERP); los días se recalculan. */
  fechasEntrega?: (string | null)[];
}

/** Renglón de la tabla del oficio. fechaEntrega y movimiento null = lo que quedó sin entregar. */
export interface RenglonOficio {
  clave: string;
  descripcion: string;
  ordenSuministro: string | null;
  fechaLimite: string;
  fechaEntrega: string | null;
  cantidadSolicitada: number;
  cantidadRecibida: number;
  factura: string | null;
  diasSancion: number | null;
  importe: number;
  movimiento: string | null;
}

export interface DatosOficio {
  pedidoId: number;
  pedido: string;
  proveedor: string;
  contrato: string | null;
  encabezado: EncabezadoOficio;
  renglones: RenglonOficio[];
  totalImporte: number;
  avisos: string[];
  tipo: TipoOficio;
}

/** Página de resultados del backend. 'pagina' empieza en 0. */
export interface Pagina<T> {
  contenido: T[];
  pagina: number;
  tamanio: number;
  totalElementos: number;
  totalPaginas: number;
}
