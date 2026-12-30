import { Component, EventEmitter, HostListener, Input, Output } from '@angular/core';
import { CommonModule } from '@angular/common';

/**
 * Las etapas de una sanción en Seguimiento (rediseño del 28/12/2026). Los nombres dicen en qué situación está lo que
 * hay en cada una; lo que hay que hacer va en la ayuda (botón «?»).
 */
export type PasoSancion = 'ACUMULANDO' | 'POR_DECIDIR' | 'PRORROGA' | 'POR_EMITIR' | 'RM';

/** Los tres bloques de la barra; cada uno cuenta una cosa distinta (órdenes, oficios o expedientes). */
export type BloqueSancion = 'ORDENES' | 'OFICIOS' | 'EXPEDIENTES';

interface DefinicionPaso {
  clave: PasoSancion;
  bloque: BloqueSancion;
  titulo: string;
  /** Aclaración corta debajo del título. */
  cuando: string;
  /** Qué cuenta el número de la etapa. */
  unidad: [string, string];
  /** Ayuda: qué hay en la etapa y qué hace Farmacia. */
  queEs: string;
  queHaces: string;
}

export const BLOQUES: { clave: BloqueSancion; titulo: string }[] = [
  { clave: 'ORDENES', titulo: 'Órdenes atrasadas' },
  { clave: 'OFICIOS', titulo: 'Oficios' },
  { clave: 'EXPEDIENTES', titulo: 'Expedientes' }
];

export const PASOS: DefinicionPaso[] = [
  {
    clave: 'ACUMULANDO', bloque: 'ORDENES', titulo: 'Acumulando pena', cuando: 'días 1 al 4 de atraso',
    unidad: ['orden', 'órdenes'],
    queEs: 'Pasó su fecha límite sin llegar completa. Cuentan los días de atraso hasta el tope del contrato; la pena es de lo que llegue tarde.',
    queHaces: 'Nada todavía: solo vigilar.'
  },
  {
    clave: 'POR_DECIDIR', bloque: 'ORDENES', titulo: '¿Cancelar o esperar?', cuando: 'no llegó completa',
    unidad: ['orden', 'órdenes'],
    queEs: 'Pasó el tope sin llegar completa (nada o solo una parte).',
    queHaces: 'Decidir por orden: cancelarla (con motivo) o esperarla hasta una fecha (se proponen 45 días). En los dos casos lo que falta va a la deductiva.'
  },
  {
    clave: 'PRORROGA', bloque: 'ORDENES', titulo: 'Con prórroga', cuando: 'se espera hasta una fecha',
    unidad: ['orden', 'órdenes'],
    queEs: 'Se decidió esperarla hasta una fecha. Lo que llegue en la prórroga lleva pena.',
    queHaces: 'Dar seguimiento con el proveedor. Se puede cambiar la fecha o cancelarla. Si la fecha pasa sin que llegue completa, se cancela sola: «Excedió la prórroga de tiempo adicional».'
  },
  {
    clave: 'POR_EMITIR', bloque: 'OFICIOS', titulo: 'Oficios por emitir', cuando: 'de pena o de deductiva',
    unidad: ['oficio', 'oficios'],
    queEs: 'De pena: uno por orden, de lo que llegó tarde, cuando la orden se cierra. De deductiva: uno por pedido, con el 10% de lo que no llegó de sus órdenes decididas.',
    queHaces: 'Descargar el Word, revisarlo y, ya firmado, registrarlo con «Emitir oficio».'
  },
  {
    clave: 'RM', bloque: 'EXPEDIENTES', titulo: 'En Recursos Materiales', cuando: 'oficios ya emitidos',
    unidad: ['expediente en curso', 'expedientes en curso'],
    queEs: 'Cada oficio emitido avanza en 6 pasos: Recursos Materiales lo hace llegar al proveedor y Recursos Financieros confirma el pago.',
    queHaces: 'Registrar el envío a RM; RM y RF confirman lo demás. Se resaltan los estancados.'
  }
];

/** Los caminos que puede seguir una orden, en nombres de etapa (para la ayuda). */
const CAMINOS: { cuando: string; pasos: string[] }[] = [
  { cuando: 'Llega completa con atraso', pasos: ['Acumulando pena', 'Oficios por emitir (pena)'] },
  { cuando: 'Llega tarde y en parte, y se cancela', pasos: ['Acumulando pena', '¿Cancelar o esperar?', 'Oficios por emitir (pena y deductiva)'] },
  { cuando: 'No llega nada y se cancela', pasos: ['Acumulando pena', '¿Cancelar o esperar?', 'Oficios por emitir (solo deductiva)'] },
  { cuando: 'No llega completa y se espera', pasos: ['¿Cancelar o esperar?', 'Oficios por emitir (deductiva)', 'Con prórroga', 'Oficios por emitir (pena de lo que llegó tarde)'] },
  { cuando: 'Se acaba la prórroga sin llegar', pasos: ['Con prórroga', 'Cancelada: excedió la prórroga de tiempo adicional', 'Oficios por emitir (pena, si algo llegó tarde)'] },
  { cuando: 'Ya emitido el oficio', pasos: ['Oficios por emitir', 'En Recursos Materiales', 'Recursos Financieros: pagó, o queda como obligación pendiente hasta que pague'] }
];

/** Nombre completo de una etapa, con su bloque: «Órdenes atrasadas · Con prórroga». */
export function nombreEtapa(paso: PasoSancion): string {
  const p = PASOS.find(x => x.clave === paso)!;
  return p.bloque === 'ORDENES' ? `${BLOQUES[0].titulo} · ${p.titulo}` : p.titulo;
}

/**
 * Barra de etapas de Seguimiento de sanciones, en tres bloques (órdenes atrasadas, oficios y expedientes), con cuántos
 * hay en cada etapa. Sin números ni flechas: una orden no recorre todas las etapas. El botón «?» abre la ayuda: los
 * caminos de una sanción y qué es cada etapa.
 */
@Component({
  selector: 'app-pasos-sancion',
  standalone: true,
  imports: [CommonModule],
  templateUrl: './pasos-sancion.component.html',
  styleUrl: './pasos-sancion.component.scss'
})
export class PasosSancionComponent {
  @Input({ required: true }) activo!: PasoSancion;
  /** Cuántos hay en cada etapa; sin dato = todavía no se carga. */
  @Input() conteos: Partial<Record<PasoSancion, number>> = {};
  @Output() elegir = new EventEmitter<PasoSancion>();

  readonly bloques = BLOQUES.map(b => ({ ...b, pasos: PASOS.filter(p => p.bloque === b.clave) }));
  readonly caminos = CAMINOS;
  ayudaAbierta = false;

  conteo(p: DefinicionPaso): string | null {
    const n = this.conteos[p.clave];
    return n == null ? null : `${n.toLocaleString('es-MX')} ${n === 1 ? p.unidad[0] : p.unidad[1]}`;
  }

  @HostListener('document:keydown.escape')
  cerrarAyuda(): void {
    this.ayudaAbierta = false;
  }
}
