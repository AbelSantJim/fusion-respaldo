import { HttpErrorResponse } from '@angular/common/http';
import { SancionPendiente } from './seguimiento.models';
import { diaSancion } from './plazos';

/** Utilidades de formato compartidas por las pantallas de Seguimiento de sanciones. */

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
 * En qué paso está un oficio por emitir: ④ si ya se puede emitir; si no, ② si tiene órdenes por decidir, ① si la
 * sanción sigue corriendo (hasta el último día que se cobra) y ③ si espera que llegue lo que falta.
 */
export function pasoDePendiente(p: SancionPendiente): 'CORRIENDO' | 'POR_DECIDIR' | 'SIN_AVANCES' | 'POR_REPORTAR' {
  if (p.listo) return 'POR_REPORTAR';
  if (p.ordenesPorDecidir > 0) return 'POR_DECIDIR';
  const dia = diaSancion(p.limiteNatural);
  return dia != null && dia <= p.diasMaximos ? 'CORRIENDO' : 'SIN_AVANCES';
}
