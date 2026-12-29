import { HttpErrorResponse } from '@angular/common/http';
import { SancionPendiente } from './seguimiento.models';
import { diaSancion } from './plazos';

/** Utilidades de formato compartidas por las pantallas de Seguimiento de sanciones. */

/** Lo que se muestra al pasar el mouse sobre «Fecha límite». */
export const AYUDA_FECHA_LIMITE = 'Fecha límite de entrega: la fecha requerida del pedido más 15 días naturales '
  + '(cuentan fines de semana y días festivos). Desde el día siguiente corre la pena.';

export function dinero(valor: number | null | undefined): string {
  return valor == null ? '—' : '$' + valor.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

/** aaaa-mm-dd → dd/mm/aaaa. */
export function fechaTexto(fecha: string | null | undefined): string {
  if (!fecha) return '—';
  const [anio, mes, dia] = fecha.substring(0, 10).split('-');
  return `${dia}/${mes}/${anio}`;
}

/** aaaa-mm-ddThh:mm:ss → dd/mm/aaaa hh:mm. */
export function registroTexto(fechaHora: string | null | undefined): string {
  if (!fechaHora) return '—';
  return `${fechaTexto(fechaHora)} ${fechaHora.substring(11, 16)}`;
}

/** Hoy como aaaa-mm-dd, en la hora local (no UTC). */
export function hoyIso(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

export function mensajeError(e: HttpErrorResponse, porDefecto: string): string {
  return (e.error && typeof e.error === 'object' && e.error.mensaje) ? e.error.mensaje : porDefecto;
}

/**
 * En qué etapa está un oficio por emitir: «Oficios por emitir» si ya se puede emitir; si no, «¿Cancelar o esperar?» si
 * tiene órdenes por decidir, «Acumulando pena» hasta el último día que se cobra y «Siguen sin llegar» si espera que
 * llegue lo que falta.
 */
export function pasoDePendiente(p: SancionPendiente): 'ACUMULANDO' | 'POR_DECIDIR' | 'PRORROGA' | 'POR_EMITIR' {
  if (p.listo) return 'POR_EMITIR';
  if (p.ordenesPorDecidir > 0) return 'POR_DECIDIR';
  const dia = diaSancion(p.limiteNatural);
  return dia != null && dia <= p.diasMaximos ? 'ACUMULANDO' : 'PRORROGA';
}
