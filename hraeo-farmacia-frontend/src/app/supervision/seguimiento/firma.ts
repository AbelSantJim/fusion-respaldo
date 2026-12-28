import { Session } from '../../auth/session';
import { AreaSancion } from './seguimiento.models';

/**
 * Nombre y oficina de la última captura de un paso, para no escribirlos cada vez. En SIGEPA se guardaban por área en el
 * equipo; en SICOMED varias personas pueden usar el mismo navegador, así que se guardan por usuario y, la primera vez, se
 * propone el nombre completo de la sesión.
 */
export function leerFirma(session: Session, area: AreaSancion): { nombre: string; oficina: string } {
  const usuario = session.usuarioActual();
  const oficinaPorOmision = area === 'FARMACIA' ? 'Farmacia' : '';
  try {
    const guardada = JSON.parse(localStorage.getItem(llave(session, area)) ?? 'null');
    if (guardada) return { nombre: guardada.nombre ?? '', oficina: guardada.oficina ?? oficinaPorOmision };
  } catch { /* sin firma guardada */ }
  return { nombre: usuario?.nombreCompleto ?? '', oficina: oficinaPorOmision };
}

export function guardarFirma(session: Session, area: AreaSancion, nombre: string, oficina: string): void {
  try {
    localStorage.setItem(llave(session, area), JSON.stringify({ nombre, oficina }));
  } catch { /* sin localStorage: se vuelve a proponer el nombre de la sesión */ }
}

function llave(session: Session, area: AreaSancion): string {
  return `sicomed.sanciones.firma.${area}.${session.usuarioActual()?.nombreUsuario ?? ''}`;
}
