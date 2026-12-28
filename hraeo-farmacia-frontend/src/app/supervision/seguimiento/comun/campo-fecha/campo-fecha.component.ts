import {
  ChangeDetectorRef,
  Component,
  ElementRef,
  EventEmitter,
  Input,
  OnDestroy,
  Output,
  ViewChild,
  forwardRef,
  inject
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { ControlValueAccessor, NG_VALUE_ACCESSOR } from '@angular/forms';

const MESES = ['enero', 'febrero', 'marzo', 'abril', 'mayo', 'junio', 'julio', 'agosto', 'septiembre', 'octubre',
  'noviembre', 'diciembre'];
/** La semana empieza en domingo, como en los calendarios de México. */
const DIAS_SEMANA = [
  { corto: 'do', largo: 'domingo' }, { corto: 'lu', largo: 'lunes' }, { corto: 'ma', largo: 'martes' },
  { corto: 'mi', largo: 'miércoles' }, { corto: 'ju', largo: 'jueves' }, { corto: 'vi', largo: 'viernes' },
  { corto: 'sá', largo: 'sábado' }
];
const ANCHO_CALENDARIO = 284;
const ALTO_CALENDARIO = 350;
/** En el modo mes, los meses van en filas de 3. */
const MESES_POR_FILA = 3;

export type TipoCampoFecha = 'dia' | 'mes';

/** Una celda del calendario: un día (modo día) o un mes (modo mes). */
interface Celda {
  /** aaaa-mm-dd o aaaa-mm. */
  valor: string;
  texto: string;
  /** Modo día: el día es del mes que se ve. */
  delMes: boolean;
  /** Hoy o el mes actual. */
  actual: boolean;
  elegido: boolean;
  /** Fuera de min / max: no se puede elegir. */
  bloqueado: boolean;
  etiqueta: string;
}

/** aaaa-mm-dd de una fecha local (sin pasar por UTC). */
function iso(fecha: Date): string {
  return `${fecha.getFullYear()}-${String(fecha.getMonth() + 1).padStart(2, '0')}-${String(fecha.getDate()).padStart(2, '0')}`;
}

/** aaaa-mm-dd o aaaa-mm (día 1) → Date local. */
function aFecha(valor: string): Date {
  const [a, m, d] = valor.split('-').map(Number);
  return new Date(a, m - 1, d || 1);
}

function esDiaValido(valor: string | null | undefined): valor is string {
  return !!valor && /^\d{4}-\d{2}-\d{2}$/.test(valor) && iso(aFecha(valor)) === valor;
}

function esMesValido(valor: string | null | undefined): valor is string {
  return !!valor && /^\d{4}-(0[1-9]|1[0-2])$/.test(valor);
}

/** dd/mm/aaaa (también d/m/aaaa, con - o . como separador, o aaaa-mm-dd pegado) → aaaa-mm-dd; null si no es fecha. */
function leerDia(texto: string): string | null {
  const t = texto.trim();
  if (esDiaValido(t)) return t;
  const m = /^(\d{1,2})[\/.-](\d{1,2})[\/.-](\d{4})$/.exec(t);
  if (!m) return null;
  const valor = `${m[3]}-${m[2].padStart(2, '0')}-${m[1].padStart(2, '0')}`;
  return esDiaValido(valor) ? valor : null;
}

/** mm/aaaa, aaaa-mm o el nombre del mes y el año ("dic 2026", "diciembre de 2026") → aaaa-mm; null si no es un mes. */
function leerMes(texto: string): string | null {
  const t = texto.trim().toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '');
  if (esMesValido(t)) return t;
  const numerico = /^(\d{1,2})[\/.-](\d{4})$/.exec(t);
  if (numerico) {
    const valor = `${numerico[2]}-${numerico[1].padStart(2, '0')}`;
    return esMesValido(valor) ? valor : null;
  }
  const nombre = /^([a-z]{3,})\.?\s+(?:de\s+)?(\d{4})$/.exec(t);
  if (!nombre) return null;
  const indice = MESES.findIndex(m => m.startsWith(nombre[1]));
  return indice < 0 ? null : `${nombre[2]}-${String(indice + 1).padStart(2, '0')}`;
}

/**
 * Campo de fecha en español: se escribe o se elige en un calendario propio (no depende del idioma del navegador).
 * Funciona con ngModel.
 * - tipo 'dia' (predeterminado): valor 'aaaa-mm-dd', se escribe dd/mm/aaaa.
 * - tipo 'mes': valor 'aaaa-mm', se ve "diciembre 2026" y se escribe mm/aaaa (o "dic 2026").
 * Solo avisa al modelo cuando lo escrito es completo y válido, o se borra todo; si al salir quedó algo incompleto,
 * vuelve a mostrar el valor anterior. Valor vacío = ''.
 *
 * El calendario se pinta dentro de <body> (posición fija) para que no lo recorten los modales ni las tarjetas.
 */
@Component({
  selector: 'app-campo-fecha',
  standalone: true,
  imports: [CommonModule],
  templateUrl: './campo-fecha.component.html',
  styleUrl: './campo-fecha.component.scss',
  providers: [{ provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => CampoFechaComponent), multi: true }]
})
export class CampoFechaComponent implements ControlValueAccessor, OnDestroy {
  private readonly cdr = inject(ChangeDetectorRef);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  @Input() tipo: TipoCampoFecha = 'dia';
  /** id del cuadro de texto, para <label for>. */
  @Input() idEntrada = '';
  /** Clases globales del cuadro de texto: 'filter-select' en filtros, 'campo' en formularios. */
  @Input() clase = 'filter-select';
  /** Más bajo y con letra chica, para barras de herramientas. */
  @Input() compacto = false;
  /** Muestra "Borrar" en el calendario; false cuando el campo nunca puede quedar vacío. */
  @Input() limpiable = true;
  /** Etiqueta para lectores de pantalla cuando no hay <label>. */
  @Input() etiquetaAria: string | null = null;
  /** Límites en el mismo formato que el valor; null = sin límite. */
  @Input() min: string | null = null;
  @Input() max: string | null = null;
  /** Se pulsó Enter en el cuadro de texto (después de tomar lo escrito). */
  @Output() confirmar = new EventEmitter<void>();

  readonly meses = MESES;
  readonly diasSemana = DIAS_SEMANA;

  valor = '';
  texto = '';
  deshabilitado = false;
  abierto = false;
  anio = 0;
  mes = 0;
  /** Celda con el foco dentro del calendario (navegación con flechas). */
  enfocado = '';
  filas: Celda[][] = [];
  posicion: { top: number | null; bottom: number | null; left: number } = { top: 0, bottom: null, left: 0 };

  @ViewChild('entrada') private entrada?: ElementRef<HTMLInputElement>;
  private panel?: HTMLElement;
  /** El panel se mueve a <body> al crearse. */
  @ViewChild('calendario') private set calendario(el: ElementRef<HTMLElement> | undefined) {
    this.panel = el?.nativeElement;
    if (this.panel && this.panel.parentElement !== document.body) document.body.appendChild(this.panel);
  }

  private alCambiar: (valor: string) => void = () => {};
  private alTocar: () => void = () => {};

  /** Las celdas se reutilizan al moverse: así no se pierde el foco entre una tecla y otra. */
  readonly porIndice = (indice: number): number => indice;

  get esMes(): boolean {
    return this.tipo === 'mes';
  }

  get placeholder(): string {
    return this.esMes ? 'mm/aaaa' : 'dd/mm/aaaa';
  }

  // ---------------------------------------------------------------- ControlValueAccessor

  writeValue(valor: string | null): void {
    this.valor = this.esValido(valor) ? valor! : '';
    this.normalizarTexto();
    if (this.abierto) this.armar();
    this.cdr.markForCheck();
  }

  registerOnChange(fn: (valor: string) => void): void {
    this.alCambiar = fn;
  }

  registerOnTouched(fn: () => void): void {
    this.alTocar = fn;
  }

  setDisabledState(deshabilitado: boolean): void {
    this.deshabilitado = deshabilitado;
    if (deshabilitado) this.cerrar(false);
    this.cdr.markForCheck();
  }

  ngOnDestroy(): void {
    this.quitarEscuchas();
    this.panel?.remove();
  }

  // ---------------------------------------------------------------- Cuadro de texto

  /** El valor está fuera de min / max (se acepta, pero se marca). */
  get fueraDeRango(): boolean {
    return !!this.valor && this.bloqueado(this.valor);
  }

  get avisoRango(): string | null {
    if (!this.fueraDeRango) return null;
    if (this.min && this.valor < this.min) return `Es anterior a ${this.mostrar(this.min)}`;
    return `Es posterior a ${this.mostrar(this.max!)}`;
  }

  escribir(evento: Event): void {
    const entrada = evento.target as HTMLInputElement;
    let t = entrada.value;
    // Al teclear solo números se ponen las diagonales (07122026 → 07/12/2026; 122026 → 12/2026). Si además se
    // teclea la diagonal, no se duplica (15/ + / → 15/).
    if ((evento as InputEvent).inputType?.startsWith('insert')) {
      t = t.replace(/\/{2,}/g, '/');
      if (this.esMes) {
        if (/^\d{3,6}$/.test(t)) t = t.slice(0, 2) + '/' + t.slice(2);
        if (/^\d{2}$/.test(t)) t += '/';
      } else {
        if (/^\d{3,8}$/.test(t)) t = t.slice(0, 2) + '/' + t.slice(2, 4) + (t.length > 4 ? '/' + t.slice(4) : '');
        if (/^\d{2}$/.test(t) || /^\d{1,2}\/\d{2}$/.test(t)) t += '/';
      }
      if (t !== entrada.value) entrada.value = t;
    }
    this.texto = t;
    if (!t.trim()) {
      this.emitir('');
    } else {
      const valor = this.esMes ? leerMes(t) : leerDia(t);
      if (valor) {
        this.emitir(valor);
        if (this.abierto) this.irA(valor, false);
      }
    }
  }

  /** Lo incompleto se descarta y lo válido se muestra completo (1/2/2026 → 01/02/2026; 12/2026 → diciembre 2026). */
  normalizarTexto(): void {
    this.texto = this.mostrar(this.valor);
    if (this.entrada) this.entrada.nativeElement.value = this.texto;
  }

  alSalir(): void {
    this.normalizarTexto();
    this.alTocar();
  }

  teclear(evento: KeyboardEvent): void {
    if (evento.key === 'Enter') {
      this.normalizarTexto();
      this.cerrar(false);
      this.confirmar.emit();
    } else if (evento.key === 'ArrowDown') {
      evento.preventDefault();
      this.abrir();
    } else if (evento.key === 'Escape' && this.abierto) {
      evento.stopPropagation();
      this.cerrar(true);
    }
  }

  // ---------------------------------------------------------------- Calendario

  alternar(): void {
    if (this.abierto) this.cerrar(true);
    else this.abrir();
  }

  abrir(): void {
    if (this.deshabilitado || this.abierto) return;
    const base = this.valor || this.ajustar(this.actual());
    this.colocar();
    this.abierto = true;
    this.irA(base, true);
    document.addEventListener('mousedown', this.clicAfuera, true);
    document.addEventListener('scroll', this.desplazamiento, true);
    window.addEventListener('resize', this.redimension);
  }

  cerrar(devolverFoco: boolean): void {
    if (!this.abierto) return;
    this.abierto = false;
    this.quitarEscuchas();
    this.cdr.markForCheck();
    if (devolverFoco) this.entrada?.nativeElement.focus();
  }

  elegir(celda: Pick<Celda, 'valor' | 'bloqueado'>): void {
    if (celda.bloqueado) return;
    this.emitir(celda.valor);
    this.normalizarTexto();
    this.alTocar();
    this.cerrar(true);
  }

  /** "Hoy" o "Este mes". */
  elegirActual(): void {
    const actual = this.actual();
    if (this.bloqueado(actual)) this.irA(this.ajustar(actual), true);
    else this.elegir({ valor: actual, bloqueado: false });
  }

  borrar(): void {
    this.emitir('');
    this.normalizarTexto();
    this.alTocar();
    this.cerrar(true);
  }

  /** Flechas del encabezado: un mes (modo día) o un año (modo mes). */
  mover(delta: number): void {
    if (this.esMes) {
      this.irA(this.desplazar(this.enfocado, delta * 12), false);
    } else {
      const f = new Date(this.anio, this.mes + delta, 1);
      this.irA(this.diaEnMes(this.enfocado, f.getFullYear(), f.getMonth()), false);
    }
  }

  elegirMes(evento: Event): void {
    this.irA(this.diaEnMes(this.enfocado, this.anio, Number((evento.target as HTMLSelectElement).value)), false);
  }

  elegirAnio(evento: Event): void {
    const anio = Number((evento.target as HTMLSelectElement).value);
    this.irA(this.esMes ? `${anio}${this.enfocado.slice(4)}` : this.diaEnMes(this.enfocado, anio, this.mes), false);
  }

  /** Años del selector: de min (o 12 años atrás) a max (o 5 adelante), incluyendo el que se ve. */
  get anios(): number[] {
    const actual = new Date().getFullYear();
    const desde = Math.min(this.min ? Number(this.min.slice(0, 4)) : actual - 12, this.anio);
    const hasta = Math.max(this.max ? Number(this.max.slice(0, 4)) : actual + 5, this.anio);
    return Array.from({ length: hasta - desde + 1 }, (_, i) => desde + i);
  }

  /**
   * Modo día: flechas = día; arriba/abajo = semana; RePág/AvPág = mes; Inicio/Fin = semana.
   * Modo mes: flechas = mes; arriba/abajo = fila de 3; RePág/AvPág = año; Inicio/Fin = fila.
   */
  teclaCalendario(evento: KeyboardEvent): void {
    if (evento.key === 'Escape') {
      evento.preventDefault();
      this.cerrar(true);
      return;
    }
    const fila = this.esMes ? MESES_POR_FILA : 7;
    const salto = this.esMes ? 12 : 0;
    const posicion = this.esMes ? aFecha(this.enfocado).getMonth() % fila : aFecha(this.enfocado).getDay();
    const saltos: Record<string, number> = {
      ArrowLeft: -1, ArrowRight: 1, ArrowUp: -fila, ArrowDown: fila, Home: -posicion, End: fila - 1 - posicion
    };
    let destino: string | null = null;
    if (evento.key in saltos) {
      destino = this.desplazar(this.enfocado, saltos[evento.key]);
    } else if (evento.key === 'PageUp' || evento.key === 'PageDown') {
      const signo = evento.key === 'PageUp' ? -1 : 1;
      if (this.esMes) {
        destino = this.desplazar(this.enfocado, signo * salto);
      } else {
        const f = aFecha(this.enfocado);
        const otro = new Date(f.getFullYear(), f.getMonth() + signo, 1);
        destino = this.diaEnMes(this.enfocado, otro.getFullYear(), otro.getMonth());
      }
    }
    if (destino) {
      evento.preventDefault();
      this.irA(destino, true);
    }
  }

  /** Salir del calendario con Tab lo cierra. */
  focoFuera(evento: FocusEvent): void {
    const siguiente = evento.relatedTarget as Node | null;
    if (siguiente && !this.panel?.contains(siguiente) && !this.host.nativeElement.contains(siguiente)) this.cerrar(false);
  }

  // ---------------------------------------------------------------- Interno

  private esValido(valor: string | null | undefined): boolean {
    return this.esMes ? esMesValido(valor) : esDiaValido(valor);
  }

  private mostrar(valor: string): string {
    if (!valor) return '';
    const [a, m, d] = valor.split('-');
    return this.esMes ? `${MESES[Number(m) - 1]} ${a}` : `${d}/${m}/${a}`;
  }

  /** Hoy o el mes actual. */
  private actual(): string {
    const hoy = iso(new Date());
    return this.esMes ? hoy.slice(0, 7) : hoy;
  }

  /** Suma días (modo día) o meses (modo mes). */
  private desplazar(valor: string, cantidad: number): string {
    const f = aFecha(valor);
    return this.esMes
      ? iso(new Date(f.getFullYear(), f.getMonth() + cantidad, 1)).slice(0, 7)
      : iso(new Date(f.getFullYear(), f.getMonth(), f.getDate() + cantidad));
  }

  private emitir(valor: string): void {
    if (valor === this.valor) return;
    this.valor = valor;
    this.alCambiar(valor);
    if (this.abierto) this.armar();
  }

  /** Muestra el mes (o el año) de la celda y le pone el foco. */
  private irA(valor: string, enfocar: boolean): void {
    const f = aFecha(valor);
    this.anio = f.getFullYear();
    this.mes = f.getMonth();
    this.enfocado = valor;
    this.armar();
    this.cdr.markForCheck();
    if (enfocar) {
      // Se pinta antes de buscar la celda: con teclas muy seguidas la vista aún no tendría el mes nuevo.
      setTimeout(() => {
        if (!this.abierto) return;
        this.cdr.detectChanges();
        (this.panel?.querySelector(`[data-valor="${this.enfocado}"]`) as HTMLElement | null)?.focus();
      });
    }
  }

  /** Modo día: seis semanas que contienen el mes visible. Modo mes: los 12 meses del año en filas de 3. */
  private armar(): void {
    const filas: Celda[][] = [];
    if (this.esMes) {
      const actual = this.actual();
      for (let i = 0; i < 12; i += MESES_POR_FILA) {
        filas.push(Array.from({ length: MESES_POR_FILA }, (_, j) => {
          const valor = `${this.anio}-${String(i + j + 1).padStart(2, '0')}`;
          return {
            valor, texto: MESES[i + j].slice(0, 3), delMes: true, actual: valor === actual, elegido: valor === this.valor,
            bloqueado: this.bloqueado(valor), etiqueta: `${MESES[i + j]} de ${this.anio}`
          };
        }));
      }
    } else {
      const primero = new Date(this.anio, this.mes, 1);
      const hoy = iso(new Date());
      for (let s = 0; s < 6; s++) {
        filas.push(Array.from({ length: 7 }, (_, d) => {
          const f = new Date(this.anio, this.mes, 1 - primero.getDay() + s * 7 + d);
          const valor = iso(f);
          return {
            valor, texto: String(f.getDate()), delMes: f.getMonth() === this.mes, actual: valor === hoy,
            elegido: valor === this.valor, bloqueado: this.bloqueado(valor),
            etiqueta: `${DIAS_SEMANA[f.getDay()].largo} ${f.getDate()} de ${MESES[f.getMonth()]} de ${f.getFullYear()}`
          };
        }));
      }
    }
    this.filas = filas;
  }

  private bloqueado(valor: string): boolean {
    return (!!this.min && valor < this.min) || (!!this.max && valor > this.max);
  }

  private ajustar(valor: string): string {
    if (this.min && valor < this.min) return this.min;
    if (this.max && valor > this.max) return this.max;
    return valor;
  }

  /** El mismo día en otro mes (31 → último día del mes si no existe). */
  private diaEnMes(valor: string, anio: number, mes: number): string {
    const dia = valor ? aFecha(valor).getDate() : 1;
    const ultimo = new Date(anio, mes + 1, 0).getDate();
    return iso(new Date(anio, mes, Math.min(dia, ultimo)));
  }

  /** Debajo del campo; arriba si no cabe. */
  private colocar(): void {
    const r = this.host.nativeElement.getBoundingClientRect();
    const abajo = window.innerHeight - r.bottom >= ALTO_CALENDARIO + 8 || r.top < ALTO_CALENDARIO + 8;
    this.posicion = {
      top: abajo ? r.bottom + 4 : null,
      bottom: abajo ? null : window.innerHeight - r.top + 4,
      left: Math.max(8, Math.min(r.left, window.innerWidth - ANCHO_CALENDARIO - 8))
    };
  }

  private readonly clicAfuera = (evento: MouseEvent): void => {
    const objetivo = evento.target as Node;
    if (!this.host.nativeElement.contains(objetivo) && !this.panel?.contains(objetivo)) this.cerrar(false);
  };

  /** Si se desplaza la página o un modal, el calendario se quedaría flotando en otro lugar: se cierra. */
  private readonly desplazamiento = (evento: Event): void => {
    if (!this.panel?.contains(evento.target as Node)) this.cerrar(false);
  };

  private readonly redimension = (): void => this.cerrar(false);

  private quitarEscuchas(): void {
    document.removeEventListener('mousedown', this.clicAfuera, true);
    document.removeEventListener('scroll', this.desplazamiento, true);
    window.removeEventListener('resize', this.redimension);
  }
}
