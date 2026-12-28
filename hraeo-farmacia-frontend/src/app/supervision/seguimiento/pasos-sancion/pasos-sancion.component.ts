import { Component, EventEmitter, Input, Output } from '@angular/core';
import { CommonModule } from '@angular/common';

/** Los pasos de una sanción en Seguimiento, en el orden del proceso (flujo del 15/12/2026). */
export type PasoSancion = 'CORRIENDO' | 'POR_DECIDIR' | 'SIN_AVANCES' | 'POR_REPORTAR' | 'RM';

interface DefinicionPaso {
  clave: PasoSancion;
  titulo: string;
  /** Cuándo o quién, debajo del título. */
  cuando: string;
  icono: string;
  /** Qué cuenta el número del paso. */
  unidad: [string, string];
  /** Guía que se ve arriba de la tabla del paso. */
  queHay: string;
  queHaces: string;
  despues: string;
}

export const PASOS: DefinicionPaso[] = [
  {
    clave: 'CORRIENDO', titulo: 'Sanción corriendo', cuando: 'días 1 al 4', icono: 'bi-stopwatch',
    unidad: ['orden', 'órdenes'],
    queHay: 'Órdenes de suministro que pasaron su fecha límite (requerida + 15 días naturales) sin llegar completas y siguen dentro de los días que se cobran (4 si el contrato no tiene otro valor). La pena crece cada día.',
    queHaces: 'Nada todavía: solo vigilar. Puedes ver el detalle del pedido y su pena hasta hoy.',
    despues: 'Si la orden llega completa pasa a ④ Emitir oficio (oficio de pena). Al día siguiente del último que se cobra (el día de decisión), las que llegaron en parte pasan a ④ (ameritan su oficio de pena por lo que falta) y de las que no llegó nada se decide en ② Decidir.'
  },
  {
    clave: 'POR_DECIDIR', titulo: 'Decidir cancelación', cuando: 'día de decisión', icono: 'bi-signpost-split',
    unidad: ['orden', 'órdenes'],
    queHay: 'Órdenes de suministro de las que no llegó nada en los días que se cobran. Mientras un pedido tenga órdenes aquí, no se puede emitir ninguno de sus oficios.',
    queHaces: 'Con «Decidir», elige por cada orden si se cancela (escribe el motivo) o se sigue esperando. Es decisión del personal: la plataforma nunca cancela sola.',
    despues: 'Cancelada pasa a ④ Emitir oficio (oficio de cancelación). No cancelada pasa a ③ Esperando entrega.'
  },
  {
    clave: 'SIN_AVANCES', titulo: 'Esperando entrega', cuando: 'incompletas', icono: 'bi-hourglass-split',
    unidad: ['orden', 'órdenes'],
    queHay: 'Órdenes que pasaron los días que se cobran sin llegar completas y no se cancelaron: se decidió seguir esperando o llegaron en parte y su oficio de pena ya se emitió. La pena ya no crece.',
    queHaces: 'Dar seguimiento con el proveedor. Si una orden que se decidió esperar ya no se recibirá, «Cancelar» (la decisión anterior queda en el historial). Las que llevan más de 30 días se marcan.',
    despues: 'Cuando llega una orden que se esperaba, pasa a ④ Emitir oficio (oficio de pena). Si cancelas una orden, va a ④ en el oficio de cancelación del pedido.'
  },
  {
    clave: 'POR_REPORTAR', titulo: 'Emitir oficio', cuando: 'Farmacia', icono: 'bi-file-earmark-text',
    unidad: ['oficio', 'oficios'],
    queHay: 'Oficios listos para emitir: de pena, uno por orden de suministro (llegó completa con atraso, o llegó en parte y amerita sanción por lo que falta), y de cancelación, uno por pedido (sus órdenes canceladas). El oficio reporta los días reales de atraso; se cobran como máximo los del contrato.',
    queHaces: 'Con «Oficio», descarga el Word y revísalo; ya firmado, regístralo con «Emitir oficio» (número y fecha).',
    despues: 'Al emitirlo se crea su expediente y pasa a ⑤ Con Recursos Materiales.'
  },
  {
    clave: 'RM', titulo: 'Con Recursos Materiales', cuando: '6 pasos', icono: 'bi-folder2-open',
    unidad: ['en curso', 'en curso'],
    queHay: 'Expedientes de los oficios emitidos, con su avance en los 6 pasos: oficio emitido, enviado a RM, recibido por RM, oficio de RM con el monto final, notificado al proveedor y pago.',
    queHaces: 'Abre el expediente para registrar el envío a RM; Recursos Materiales confirma sus pasos desde su pantalla. Los estancados (sin avance en muchos días) se resaltan.',
    despues: 'Termina cuando el proveedor paga o no paga (ver «Concluidas»).'
  }
];

/**
 * Barra de pasos de Seguimiento de sanciones: los cinco pasos en el orden del proceso, con cuántos hay en cada uno, y la
 * guía del paso elegido (qué hay, qué hacer y a dónde pasa después). Un pedido puede saltarse pasos: si llega completo
 * antes del día de decisión va directo de ① a ④.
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
  /** Cuántos hay en cada paso; sin dato = todavía no se carga. */
  @Input() conteos: Partial<Record<PasoSancion, number>> = {};
  @Output() elegir = new EventEmitter<PasoSancion>();

  readonly pasos = PASOS;

  get guia(): DefinicionPaso {
    return PASOS.find(p => p.clave === this.activo) ?? PASOS[0];
  }

  /** Los pasos anteriores al elegido se ven como ya recorridos. */
  antes(i: number): boolean {
    return i < PASOS.findIndex(p => p.clave === this.activo);
  }

  conteo(p: DefinicionPaso): string | null {
    const n = this.conteos[p.clave];
    return n == null ? null : `${n.toLocaleString('es-MX')} ${n === 1 ? p.unidad[0] : p.unidad[1]}`;
  }
}
