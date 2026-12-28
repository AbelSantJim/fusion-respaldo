import { Session } from '../../auth/session';
import { AreaRescision } from './rescision.models';

/** Utilidades de Rescisión de contratos. */

/** Nombre y oficina de la última captura de cada área (para no escribirlos cada vez). */
/**
 * Nombre y oficina de la última captura, para no escribirlos cada vez. En SICOMED varias personas pueden usar el mismo
 * navegador: se guardan por usuario y, la primera vez, se propone el nombre completo de la sesión.
 */
export function firmaGuardada(session: Session, area: AreaRescision): { nombre: string; oficina: string } {
  const porDefecto = area === 'FARMACIA' ? 'Farmacia' : '';
  try {
    const guardada = JSON.parse(localStorage.getItem(claveFirma(session, area)) ?? 'null');
    if (guardada) return { nombre: guardada.nombre ?? '', oficina: guardada.oficina ?? porDefecto };
  } catch { /* sin firma guardada */ }
  return { nombre: session.usuarioActual()?.nombreCompleto ?? '', oficina: porDefecto };
}

export function guardarFirma(session: Session, area: AreaRescision, nombre: string, oficina: string): void {
  try {
    localStorage.setItem(claveFirma(session, area), JSON.stringify({ nombre, oficina }));
  } catch { /* sin localStorage: se vuelve a proponer el nombre de la sesión */ }
}

function claveFirma(session: Session, area: AreaRescision): string {
  return `sicomed.rescision.firma.${area}.${session.usuarioActual()?.nombreUsuario ?? ''}`;
}

/** «1 orden», «N órdenes». */
export function ordenes(n: number): string {
  return `${n} ${n === 1 ? 'orden' : 'órdenes'}`;
}
