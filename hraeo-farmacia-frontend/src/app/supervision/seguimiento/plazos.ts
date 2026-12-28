// Plazos de la sanción: copia de las funciones de pages/pedidos/pedidos-utilidades.ts de SIGEPA que usa el Seguimiento
// de sanciones (fecha límite natural = requerida + 15 días, día de sanción, día de decisión).


/** Días entre hoy y una fecha aaaa-mm-dd (negativo si ya pasó). Se compara en hora local. */
export function diasHasta(fecha: string): number {
  const hoy = new Date();
  hoy.setHours(0, 0, 0, 0);
  return diasEntre(hoy, aFecha(fecha));
}

function diasEntre(desde: Date, hasta: Date): number {
  return Math.round((hasta.getTime() - desde.getTime()) / 86_400_000);
}

function aFecha(fecha: string): Date {
  const [anio, mes, dia] = fecha.split('-').map(Number);
  return new Date(anio, mes - 1, dia);
}

/** Días naturales que tiene el proveedor desde la fecha requerida (proceso de Farmacia, 11/12/2026). */
export const DIAS_PLAZO = 15;

/**
 * Días que se cobran como máximo en un contrato sin valor capturado (igual que
 * SancionRepository.DIAS_SANCION_PREDETERMINADOS; flujo del 15/12/2026). Ahí la sanción se congela; el día siguiente es
 * el de decisión: Farmacia decide si cancela cada orden de suministro de la que no llegó nada. Cada contrato puede tener
 * otro valor: el backend lo manda como diasMaximos.
 */
export const DIA_EMISION_SANCION = 4;

/** Fecha límite natural (aaaa-mm-dd): fecha requerida + 15 días, sin recorrer fines de semana. */
export function limiteNatural(fechaRequerida: string | null | undefined): string | null {
  if (!fechaRequerida) return null;
  const d = aFecha(fechaRequerida.substring(0, 10));
  d.setDate(d.getDate() + DIAS_PLAZO);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/** Días entre la fecha límite natural y la del ERP (positivo: el ERP da más días). null si falta alguna. */
export function diferenciaLimites(natural: string | null | undefined, erp: string | null | undefined): number | null {
  if (!natural || !erp) return null;
  return diasEntre(aFecha(natural.substring(0, 10)), aFecha(erp.substring(0, 10)));
}

/** Día de sanción contado desde la fecha límite natural: 1 el día siguiente; null si no ha vencido o no tiene fecha. */
export function diaSancion(limite: string | null | undefined): number | null {
  if (!limite) return null;
  const dia = -diasHasta(limite.substring(0, 10));
  return dia >= 1 ? dia : null;
}

/** 1er, 2do, 3er, 4to… y desde el 5 «5º», «6º»… */
function ordinal(n: number): string {
  return ['1er', '2do', '3er', '4to'][n - 1] ?? `${n}º`;
}

/**
 * Etiqueta del plazo de la sanción (recibe la fecha límite natural y el tope del contrato): hasta el tope la sanción
 * corre; el día siguiente es el de decisión (la sanción ya está congelada); después, pasó la decisión. null si no ha vencido.
 */
export function etiquetaPlazoSancion(limite: string | null | undefined,
                                     diasMaximos: number = DIA_EMISION_SANCION): { texto: string; clase: string } | null {
  const dia = diaSancion(limite);
  if (dia == null) return null;
  if (dia <= diasMaximos) {
    return { texto: `${ordinal(dia)} día de sanción${dia === diasMaximos ? ' (último que se cobra)' : ''}`, clase: 'plazo-margen' };
  }
  if (dia === diasMaximos + 1) {
    return { texto: `Día de decisión (${diasMaximos + 1}º día)`, clase: 'plazo-ultimo' };
  }
  return { texto: `Pasó el día de decisión (día ${dia})`, clase: 'plazo-vencido' };
}
