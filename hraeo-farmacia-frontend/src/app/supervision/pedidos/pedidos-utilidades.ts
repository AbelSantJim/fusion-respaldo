import { PedidoItem, Semaforo } from './pedidos-api';

// Reglas de pantalla de Pedidos, iguales a las de SIGEPA (pages/pedidos/pedidos-utilidades.ts).

/** Días que faltan para considerar una entrega "próxima". Igual que ServicioPedidosProveedor.DIAS_AVISO. */
export const DIAS_AVISO = 7;

export const NOMBRE_SEMAFORO: Record<Semaforo, string> = {
  red: 'Vencidos', yellow: 'Por vencer', blue: 'En tiempo', green: 'Entregados a tiempo', purple: 'Entregados con retraso',
  gray: 'Cancelados o sin afectar',
};

/** aaaa-mm-dd → dd/mm/aaaa; '' si no hay fecha. */
export function fechaTexto(fecha: string | null | undefined): string {
  if (!fecha) return '';
  const [anio, mes, dia] = fecha.slice(0, 10).split('-');
  return `${dia}/${mes}/${anio}`;
}

/** Intelisis usa 2099 para "sin caducidad". */
export function caducidadTexto(fecha: string | null): string {
  if (!fecha) return '—';
  return fecha.startsWith('2099-') ? 'Sin caducidad' : fechaTexto(fecha);
}

/** Pena convencional o, si no hay, deducción. */
export function totalSancion(p: PedidoItem): number {
  if (!p.sancion) return 0;
  return p.sancion.totalPena > 0 ? p.sancion.totalPena : p.sancion.totalDeduccion;
}

export function nombreProveedor(p: PedidoItem): string {
  return p.proveedorNombre || p.proveedor || '';
}

/**
 * verde = concluido a tiempo; morado = concluido después de la fecha límite; gris = cancelado, sin afectar o sin fecha;
 * rojo = fecha límite vencida; amarillo = vence en los próximos DIAS_AVISO días; azul = en tiempo. Igual que el backend.
 */
export function semaforo(p: PedidoItem): Semaforo {
  const estatus = (p.estatus ?? '').toUpperCase();
  if (estatus === 'CONCLUIDO') {
    const retraso = diasRetraso(p);
    return retraso != null && retraso > 0 ? 'purple' : 'green';
  }
  if (estatus === 'CANCELADO' || estatus === 'SINAFECTAR' || !p.fechaEntrega) return 'gray';
  const dias = diasHasta(p.fechaEntrega);
  if (dias < 0) return 'red';
  if (dias <= DIAS_AVISO) return 'yellow';
  return 'blue';
}

export function textoSemaforo(p: PedidoItem): string {
  switch (semaforo(p)) {
    case 'green': {
      const retraso = diasRetraso(p);
      if (retraso == null) return 'Concluido';
      return retraso === 0 ? 'Entregado a tiempo (el día límite)' : `Entregado a tiempo (${-retraso} día(s) antes)`;
    }
    case 'purple': return `Entregado con ${diasRetraso(p)} día(s) de retraso`;
    case 'red': return `Vencido hace ${-diasHasta(p.fechaEntrega!)} día(s)`;
    case 'yellow': {
      const dias = diasHasta(p.fechaEntrega!);
      return dias === 0 ? 'Se entrega hoy' : `Se entrega en ${dias} día(s)`;
    }
    case 'blue': return 'En tiempo';
    default:
      if ((p.estatus ?? '').toUpperCase() === 'SINAFECTAR') return 'Sin afectar en Intelisis';
      return p.fechaEntrega ? (p.estatus ?? 'Sin estatus') : 'Sin fecha límite de entrega';
  }
}

/** Días que la entrega real pasó de la fecha límite (negativo si llegó antes); null si falta alguna fecha. */
export function diasRetraso(p: PedidoItem): number | null {
  if (!p.fechaEntrega || !p.fechaRealEntrega) return null;
  return diasEntre(aFecha(p.fechaEntrega), aFecha(p.fechaRealEntrega));
}

/** Días entre hoy y una fecha aaaa-mm-dd (negativo si ya pasó), en hora local. */
export function diasHasta(fecha: string): number {
  const hoy = new Date();
  hoy.setHours(0, 0, 0, 0);
  return diasEntre(hoy, aFecha(fecha));
}

function diasEntre(desde: Date, hasta: Date): number {
  return Math.round((hasta.getTime() - desde.getTime()) / 86_400_000);
}

function aFecha(fecha: string): Date {
  const [anio, mes, dia] = fecha.slice(0, 10).split('-').map(Number);
  return new Date(anio, mes - 1, dia);
}

/** Días naturales que tiene el proveedor desde la fecha requerida. */
export const DIAS_PLAZO = 15;

/** Fecha límite natural (aaaa-mm-dd): fecha requerida + 15 días. */
export function limiteNatural(fechaRequerida: string | null | undefined): string | null {
  if (!fechaRequerida) return null;
  const d = aFecha(fechaRequerida);
  d.setDate(d.getDate() + DIAS_PLAZO);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

function ordinal(n: number): string {
  return ['1er', '2do', '3er', '4to'][n - 1] ?? `${n}º`;
}

/**
 * Plazo de la sanción contado desde la fecha límite natural: hasta los días máximos del contrato la sanción corre; el
 * día siguiente es el de decisión. Como en SIGEPA, después del día de decisión (o si no ha vencido) no se muestra.
 */
export function etiquetaPlazoSancion(p: PedidoItem): string | null {
  if (!p.sancion) return null;
  const limite = limiteNatural(p.fechaRequerida) ?? p.fechaEntrega;
  if (!limite) return null;
  const dia = -diasHasta(limite);
  const maximos = p.sancion.diasMaximos;
  if (dia < 1 || dia > maximos + 1) return null;
  if (dia <= maximos) return `${ordinal(dia)} día de sanción${dia === maximos ? ' (último que se cobra)' : ''}`;
  return `Día de decisión (${maximos + 1}º día)`;
}

export const dinero = (v: number | null | undefined): string =>
  v === null || v === undefined ? '—' : v.toLocaleString('es-MX', { style: 'currency', currency: 'MXN' });

export const cantidad = (v: number | null | undefined): string =>
  v === null || v === undefined ? '—' : v.toLocaleString('es-MX', { maximumFractionDigits: 2 });

const MESES = ['enero', 'febrero', 'marzo', 'abril', 'mayo', 'junio', 'julio', 'agosto', 'septiembre', 'octubre', 'noviembre', 'diciembre'];
export const nombreMes = (anio: number, mes: number): string => `${MESES[mes - 1]} ${anio}`;
