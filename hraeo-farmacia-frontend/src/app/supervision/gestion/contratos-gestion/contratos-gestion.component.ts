import { ChangeDetectorRef, Component, OnDestroy, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Observable, Subscription } from 'rxjs';
import { CampoFechaComponent } from '../../seguimiento/comun/campo-fecha/campo-fecha.component';
import {
  ContratoCompleto, ContratoGestion, DetalleContratoGestion, MedicamentoOpcion, PartidaGestion, PeriodoGestion,
  ProveedorOpcion
} from '../contratos-gestion.models';
import { ContratosGestionService } from '../gestion.service';

interface PartidaForm {
  id: number | null; clave: string | null; texto: string; unidad: string;
  minimo: number | null; maximo: number | null; costo: number | null; opciones: MedicamentoOpcion[];
}

interface PeriodoForm {
  id: number | null; tipo: string; ejercicio: number | null; noProcedimiento: string; estatus: string;
  fechaEmision: string; vigenteA: string; partidas: PartidaForm[];
}

interface Editor {
  id: number | null; proveedorClave: string | null; proveedorTexto: string; numero: string; observaciones: string;
  periodos: PeriodoForm[];
}

/**
 * Gestión de contratos: lista los del ERP (Intelisis, solo lectura) y los propios (origen SISTEMA). El alta y el cambio
 * de un contrato propio se hacen de un solo jalón: datos generales, un periodo por ejercicio (plurianual = varios) y
 * las partidas de cada periodo, igual que se capturan en Intelisis.
 */
@Component({
  selector: 'app-contratos-gestion',
  standalone: true,
  imports: [CommonModule, FormsModule, CampoFechaComponent],
  templateUrl: './contratos-gestion.component.html',
  styleUrl: './contratos-gestion.component.scss'
})
export class ContratosGestionComponent implements OnInit, OnDestroy {
  readonly tipos = ['CONTRATO', 'ABIERTO', 'PLURIANUAL', 'AMPLIACION'];
  readonly estatus = ['BORRADOR', 'PENDIENTE', 'CONCLUIDO', 'CANCELADO'];

  contratos: ContratoGestion[] = [];
  busqueda = '';
  origen = '';
  cargando = true;
  error: string | null = null;
  aviso: string | null = null;

  detalle: DetalleContratoGestion | null = null;
  editor: Editor | null = null;
  errorEditor: string | null = null;
  guardando = false;
  proveedorOpciones: ProveedorOpcion[] = [];

  private readonly cdr = inject(ChangeDetectorRef);
  private readonly api = inject(ContratosGestionService);
  private readonly subs = new Subscription();
  private temporizador?: ReturnType<typeof setTimeout>;

  ngOnInit(): void { this.consultar(); }

  ngOnDestroy(): void {
    this.subs.unsubscribe();
    clearTimeout(this.temporizador);
  }

  get propios(): number { return this.contratos.filter(c => c.origen === 'SISTEMA').length; }

  consultar(): void {
    this.cargando = true;
    this.error = null;
    this.subs.add(this.api.listar(this.busqueda, this.origen).subscribe({
      next: c => { this.contratos = c; this.cargando = false; this.cdr.markForCheck(); },
      error: e => { this.error = this.mensaje(e, 'No fue posible consultar los contratos.'); this.cargando = false; this.cdr.markForCheck(); }
    }));
  }

  restablecer(): void { this.busqueda = ''; this.origen = ''; this.consultar(); }

  esPropio(origen: string): boolean { return origen === 'SISTEMA'; }

  // ------------------------------------------------------------------ Detalle (solo lectura)

  ver(c: ContratoGestion): void { this.abrirDetalle(c.clave); }

  private abrirDetalle(clave: string): void {
    this.subs.add(this.api.detalle(clave).subscribe({
      next: d => { this.detalle = d; this.cdr.markForCheck(); },
      error: e => this.avisar(this.mensaje(e, 'No fue posible cargar el contrato.'))
    }));
  }

  cerrarDetalle(): void { this.detalle = null; }

  bajaContrato(d: DetalleContratoGestion): void {
    const id = d.contrato.id;
    if (id === null || !confirm(`¿Dar de baja el contrato ${d.contrato.numero} con todos sus periodos y partidas?`)) return;
    this.subs.add(this.api.baja(id).subscribe({
      next: () => { this.detalle = null; this.avisar('Contrato dado de baja.'); this.consultar(); },
      error: e => this.avisar(this.mensaje(e, 'No fue posible dar de baja el contrato.'))
    }));
  }

  // ------------------------------------------------------------------ Editor (alta y cambio completos)

  nuevoContrato(): void {
    this.errorEditor = null;
    this.proveedorOpciones = [];
    const anio = new Date().getFullYear();
    this.editor = { id: null, proveedorClave: null, proveedorTexto: '', numero: '', observaciones: '',
      periodos: [this.periodoVacio(anio, 'CONTRATO')] };
  }

  editarContrato(d: DetalleContratoGestion): void {
    const c = d.contrato;
    this.errorEditor = null;
    this.proveedorOpciones = [];
    // Solo los periodos propios se editan: los del ERP quedan intactos y no viajan al servidor
    const periodos = d.periodos.filter(p => this.esPropio(p.origen)).sort((a, b) => (a.ejercicio ?? 0) - (b.ejercicio ?? 0))
      .map(p => this.periodoDe(p));
    this.detalle = null;
    this.editor = { id: c.id, proveedorClave: c.proveedorClave, proveedorTexto: c.proveedor ?? c.proveedorClave ?? '',
      numero: c.numero ?? '', observaciones: c.observaciones ?? '',
      periodos: periodos.length ? periodos : [this.periodoVacio(new Date().getFullYear(), 'CONTRATO')] };
  }

  cancelarEditor(): void {
    if (this.guardando) return;
    this.editor = null;
  }

  private periodoVacio(ejercicio: number, tipo: string): PeriodoForm {
    return {
      id: null, tipo, ejercicio, noProcedimiento: '', estatus: 'PENDIENTE',
      fechaEmision: `${ejercicio}-01-01`, vigenteA: `${ejercicio}-12-31`, partidas: [this.partidaVacia()]
    };
  }

  actualizarFechasEjercicio(p: PeriodoForm): void {
    const ejercicio = p.ejercicio;
    if (ejercicio === null || !Number.isInteger(ejercicio) || ejercicio < 2000 || ejercicio > 2100) return;
    p.fechaEmision = `${ejercicio}-01-01`;
    p.vigenteA = `${ejercicio}-12-31`;
  }

  private partidaVacia(): PartidaForm {
    return { id: null, clave: null, texto: '', unidad: '', minimo: null, maximo: null, costo: null, opciones: [] };
  }

  private periodoDe(p: PeriodoGestion): PeriodoForm {
    return { id: p.id, tipo: p.tipo, ejercicio: p.ejercicio, noProcedimiento: p.noProcedimiento ?? '', estatus: p.estatus,
      fechaEmision: p.fechaEmision ?? '', vigenteA: p.vigenteA ?? '', partidas: p.partidas.map(pa => this.partidaDe(pa)) };
  }

  private partidaDe(pa: PartidaGestion): PartidaForm {
    return { id: pa.id, clave: pa.clave, texto: `${pa.clave} · ${pa.descripcion ?? ''}`, unidad: pa.unidad ?? '',
      minimo: pa.minimo, maximo: pa.maximo, costo: pa.costo, opciones: [] };
  }

  /** Agrega el ejercicio siguiente: copia procedimiento, fechas (un año después) y medicinas del último; el contrato queda plurianual. */
  agregarEjercicioSiguiente(copiarMedicinas: boolean): void {
    const e = this.editor;
    if (!e || e.periodos.length >= 2) return;
    const ultimo = e.periodos.reduce((a, b) => (b.ejercicio ?? 0) >= (a.ejercicio ?? 0) ? b : a);
    const anio = (ultimo.ejercicio ?? new Date().getFullYear()) + 1;
    for (const p of e.periodos) if (p.tipo === 'CONTRATO' || p.tipo === 'ABIERTO') p.tipo = 'PLURIANUAL';
    const nuevo = this.periodoVacio(anio, 'PLURIANUAL');
    nuevo.noProcedimiento = ultimo.noProcedimiento;
    nuevo.estatus = ultimo.estatus === 'CANCELADO' ? 'PENDIENTE' : ultimo.estatus;
    nuevo.fechaEmision = this.masUnAnio(ultimo.fechaEmision);
    nuevo.vigenteA = this.masUnAnio(ultimo.vigenteA);
    if (copiarMedicinas && ultimo.partidas.length) {
      nuevo.partidas = ultimo.partidas.filter(p => p.clave).map(p => ({ ...p, id: null, opciones: [] }));
      if (!nuevo.partidas.length) nuevo.partidas = [this.partidaVacia()];
    }
    e.periodos.push(nuevo);
    this.cdr.markForCheck();
  }

  private masUnAnio(fecha: string): string {
    if (!fecha) return '';
    const [a, m, d] = fecha.split('-').map(Number);
    // 29 de febrero: se queda en el último día de febrero del año siguiente
    const f = new Date(a + 1, m - 1, d);
    if (f.getMonth() !== m - 1) f.setDate(0);
    return `${f.getFullYear()}-${String(f.getMonth() + 1).padStart(2, '0')}-${String(f.getDate()).padStart(2, '0')}`;
  }

  quitarPeriodo(i: number): void {
    const e = this.editor;
    if (!e || e.periodos.length < 2) return;
    const p = e.periodos[i];
    if (p.id !== null && !confirm(`¿Quitar el ejercicio ${p.ejercicio} con sus medicinas? Se da de baja al guardar.`)) return;
    e.periodos.splice(i, 1);
  }

  agregarPartida(p: PeriodoForm): void { p.partidas.push(this.partidaVacia()); }

  quitarPartida(p: PeriodoForm, i: number): void { p.partidas.splice(i, 1); }

  importeMaximo(p: PeriodoForm): number {
    return p.partidas.reduce((s, x) => s + (x.maximo ?? 0) * (x.costo ?? 0), 0);
  }

  get importeTotal(): number {
    return this.editor ? this.editor.periodos.reduce((s, p) => s + this.importeMaximo(p), 0) : 0;
  }

  /** Búsqueda con espera de 300 ms para no consultar en cada tecla. */
  buscarProveedor(): void {
    const e = this.editor;
    if (!e) return;
    e.proveedorClave = null;
    clearTimeout(this.temporizador);
    this.temporizador = setTimeout(() => this.subs.add(this.api.proveedores(e.proveedorTexto.trim()).subscribe(o => {
      this.proveedorOpciones = o; this.cdr.markForCheck();
    })), 300);
  }

  elegirProveedor(p: ProveedorOpcion): void {
    if (!this.editor) return;
    this.editor.proveedorClave = p.clave;
    this.editor.proveedorTexto = p.nombre ?? p.clave ?? '';
    this.proveedorOpciones = [];
  }

  buscarMedicina(pa: PartidaForm): void {
    pa.clave = null;
    clearTimeout(this.temporizador);
    this.temporizador = setTimeout(() => this.subs.add(this.api.medicamentos(pa.texto.trim()).subscribe(o => {
      pa.opciones = o; this.cdr.markForCheck();
    })), 300);
  }

  elegirMedicina(pa: PartidaForm, m: MedicamentoOpcion): void {
    pa.clave = m.clave;
    pa.texto = `${m.clave} · ${m.descripcion ?? ''}`;
    if (!pa.unidad && m.unidad) pa.unidad = m.unidad;
    pa.opciones = [];
  }

  /** Revisa lo evidente antes de enviar; el servidor vuelve a validar todo. */
  private problema(e: Editor): string | null {
    if (!e.numero.trim()) return 'Escribe el número de contrato.';
    if (!e.proveedorClave) return 'Elige el proveedor de la lista de resultados.';
    if (e.periodos.some(p => p.tipo === 'PLURIANUAL') && e.periodos.length > 2) return 'Un contrato plurianual solo puede tener dos ejercicios.';
    const plurianuales = e.periodos.filter(p => p.tipo === 'PLURIANUAL').map(p => p.ejercicio ?? 0).sort();
    if (plurianuales.length === 2 && plurianuales[1] - plurianuales[0] !== 1) return 'Los dos ejercicios de un contrato plurianual deben ser años consecutivos.';
    const vistos = new Set<string>();
    for (const p of e.periodos) {
      if (!p.ejercicio || p.ejercicio < 2000 || p.ejercicio > 2100) return 'Cada periodo necesita un ejercicio (año) válido.';
      const llave = `${p.tipo}/${p.ejercicio}`;
      if (vistos.has(llave)) return `El ejercicio ${p.ejercicio} está repetido con el mismo tipo.`;
      vistos.add(llave);
      if (p.fechaEmision && p.vigenteA && p.vigenteA < p.fechaEmision) return `Ejercicio ${p.ejercicio}: la vigencia es anterior a la emisión.`;
      if (!p.partidas.length && (p.estatus === 'PENDIENTE' || p.estatus === 'CONCLUIDO')) {
        return `Ejercicio ${p.ejercicio}: agrega al menos una medicina (o déjalo en BORRADOR).`;
      }
      const medicinas = new Set<string>();
      for (const pa of p.partidas) {
        if (!pa.clave) return `Ejercicio ${p.ejercicio}: elige cada medicina de la lista de resultados (o quita la fila vacía).`;
        if (medicinas.has(pa.clave)) return `Ejercicio ${p.ejercicio}: hay una medicina repetida.`;
        medicinas.add(pa.clave);
        if (pa.minimo === null || pa.maximo === null || pa.costo === null) return `Ejercicio ${p.ejercicio}: faltan mínimo, máximo o costo en una medicina.`;
        if (pa.minimo > pa.maximo) return `Ejercicio ${p.ejercicio}: el mínimo no puede ser mayor que el máximo.`;
      }
    }
    return null;
  }

  guardar(): void {
    const e = this.editor;
    if (!e || this.guardando) return;
    const p = this.problema(e);
    if (p) { this.errorEditor = p; return; }
    const cuerpo: ContratoCompleto = {
      proveedorClave: e.proveedorClave, numero: e.numero.trim(), observaciones: e.observaciones.trim() || null,
      periodos: e.periodos.map(x => ({
        id: x.id, tipo: x.tipo, ejercicio: x.ejercicio, noProcedimiento: x.noProcedimiento.trim() || null, estatus: x.estatus,
        fechaEmision: x.fechaEmision || null, vigenteA: x.vigenteA || null,
        partidas: x.partidas.map(pa => ({ id: pa.id, clave: pa.clave, unidad: pa.unidad.trim() || null,
          minimo: pa.minimo, maximo: pa.maximo, costo: pa.costo }))
      }))
    };
    this.guardando = true;
    this.errorEditor = null;
    const peticion: Observable<unknown> = e.id === null ? this.api.crear(cuerpo) : this.api.actualizar(e.id, cuerpo);
    this.subs.add(peticion.subscribe({
      next: () => {
        this.guardando = false;
        this.editor = null;
        this.avisar(e.id === null ? 'Contrato creado.' : 'Contrato actualizado.');
        this.consultar();
      },
      error: err => {
        this.guardando = false;
        this.errorEditor = this.mensaje(err, 'No fue posible guardar el contrato.');
        this.cdr.markForCheck();
      }
    }));
  }

  private avisar(texto: string): void { this.aviso = texto; this.cdr.markForCheck(); }

  private mensaje(e: { error?: { mensaje?: string } }, porOmision: string): string {
    return e?.error?.mensaje || porOmision;
  }
}
