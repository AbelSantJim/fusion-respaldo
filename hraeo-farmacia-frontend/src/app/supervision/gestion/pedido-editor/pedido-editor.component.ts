import { ChangeDetectorRef, Component, OnDestroy, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Observable, Subscription } from 'rxjs';
import {
  ContratoOpcionPedido, DetallePedidoGestion, PartidaOpcionPedido, PedidoCompleto, PedidoEnCurso
} from '../pedidos-gestion.models';
import { PedidosGestionService } from '../gestion.service';

/** Plazo de entrega de Farmacia, en días naturales desde la emisión. */
const PLAZO_DIAS = 15;

/** aaaa-mm-dd en hora local (toISOString usa UTC y de noche daría el día siguiente). */
function fechaLocal(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

function sumarDias(fecha: string, dias: number): string {
  const d = new Date(fecha + 'T00:00:00');
  d.setDate(d.getDate() + dias);
  return fechaLocal(d);
}

/** Partida del contrato con lo que se captura para este pedido (cantidad vacía o 0 = no se pide). */
interface Fila extends PartidaOpcionPedido {
  renglonId: number | null; cantidad: number | null; ordenSuministro: string;
}

/**
 * Alta y cambio de un pedido propio (origen SISTEMA) de un solo jalón: encabezado, fechas y las medicinas, elegidas
 * entre las partidas del contrato. Los pedidos del ERP (Intelisis) se muestran como solo lectura.
 */
@Component({
  selector: 'app-pedido-editor',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink],
  templateUrl: './pedido-editor.component.html',
  styleUrl: './pedido-editor.component.scss'
})
export class PedidoEditorComponent implements OnInit, OnDestroy {
  readonly estatus = ['BORRADOR', 'PENDIENTE', 'CONCLUIDO', 'CANCELADO'];
  readonly anioEnCurso = new Date().getFullYear();
  /** Ejercicios del contrato; si hay más de uno (plurianual) el pedido sale de uno solo, elegido aquí. */
  ejercicios: number[] = [];
  ejercicio: number | null = null;
  /** Pedidos propios PENDIENTE del contrato: hay que cancelarlos (o concluirlos) antes de hacer otro. */
  enCurso: PedidoEnCurso[] = [];
  /** Estatus guardado del pedido que se edita (para ofrecer cancelarlo). */
  estatusGuardado: string | null = null;

  id: number | null = null;
  cargando = false;
  soloLectura: DetallePedidoGestion | null = null;
  error: string | null = null;
  guardando = false;

  contrato: ContratoOpcionPedido | null = null;
  contratoTexto = '';
  contratoOpciones: ContratoOpcionPedido[] = [];
  folio = '';
  estatusPedido = 'PENDIENTE';
  noProcedimiento = '';
  proyecto = '';
  tipoLicitacion = '';
  /** Emisión: hoy por omisión. Límite de entrega: emisión + 15 días naturales por omisión; las dos se pueden cambiar. */
  fechaEmision = fechaLocal(new Date());
  fechaEntrega = sumarDias(this.fechaEmision, PLAZO_DIAS);
  /** La fecha límite sigue a la emisión mientras no se cambie a mano. */
  private limiteManual = false;
  fechaConclusion = '';

  filas: Fila[] = [];
  filtro = '';
  soloElegidas = false;

  private readonly cdr = inject(ChangeDetectorRef);
  private readonly api = inject(PedidosGestionService);
  private readonly ruta = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly subs = new Subscription();
  private temporizador?: ReturnType<typeof setTimeout>;

  ngOnInit(): void {
    const id = Number(this.ruta.snapshot.paramMap.get('id'));
    if (Number.isInteger(id) && id > 0) this.cargar(id);
  }

  ngOnDestroy(): void {
    this.subs.unsubscribe();
    clearTimeout(this.temporizador);
  }

  private cargar(id: number): void {
    this.id = id;
    this.cargando = true;
    this.subs.add(this.api.detalle(id).subscribe({
      next: d => {
        if (d.origen !== 'SISTEMA') {
          this.soloLectura = d;
          this.cargando = false;
          this.cdr.markForCheck();
          return;
        }
        this.folio = d.folio ?? '';
        this.estatusPedido = d.estatus;
        this.estatusGuardado = d.estatus;
        this.noProcedimiento = d.noProcedimiento ?? '';
        this.proyecto = d.proyecto ?? '';
        this.tipoLicitacion = d.tipoLicitacion ?? '';
        this.fechaEmision = d.fechaEmision ?? '';
        this.fechaEntrega = d.fechaEntrega ?? '';
        this.limiteManual = true;
        this.fechaConclusion = d.fechaConclusion ?? '';
        if (d.contratoClave) {
          this.contrato = { clave: d.contratoClave, numero: d.contrato ?? '', proveedor: d.proveedor, proveedorClave: d.proveedorClave,
            origen: d.contratoOrigen ?? 'ERP', ejercicioMin: null, ejercicioMax: null };
          this.contratoTexto = d.contrato ?? '';
          this.cargarPartidas(d);
        } else {
          this.cargando = false;
        }
        this.cdr.markForCheck();
      },
      error: e => { this.error = this.mensaje(e, 'No fue posible cargar el pedido.'); this.cargando = false; this.cdr.markForCheck(); }
    }));
  }

  // ------------------------------------------------------------------ Contrato y partidas

  buscarContrato(): void {
    clearTimeout(this.temporizador);
    this.temporizador = setTimeout(() => this.subs.add(this.api.contratos(this.contratoTexto.trim()).subscribe(o => {
      this.contratoOpciones = o; this.cdr.markForCheck();
    })), 300);
  }

  elegirContrato(c: ContratoOpcionPedido): void {
    if (this.contrato?.clave === c.clave) { this.contratoOpciones = []; return; }
    if (this.elegidas.length && !confirm('Al cambiar de contrato se quitan las medicinas capturadas. ¿Continuar?')) return;
    this.contrato = c;
    this.contratoTexto = c.numero;
    this.contratoOpciones = [];
    this.cargando = true;
    this.cargarPartidas(null);
  }

  private cargarEnCurso(): void {
    if (!this.contrato) { this.enCurso = []; return; }
    this.subs.add(this.api.enCurso(this.contrato.clave, this.id ?? 0).subscribe({
      next: e => { this.enCurso = e; this.cdr.markForCheck(); },
      error: () => { this.enCurso = []; this.cdr.markForCheck(); }
    }));
  }

  /** Con un pedido propio en curso en el contrato, este solo puede guardarse como BORRADOR o CANCELADO. */
  get bloqueado(): boolean { return this.consume && this.enCurso.length > 0; }

  cancelarEnCurso(p: PedidoEnCurso): void {
    if (this.guardando || !confirm(`¿Cancelar el pedido ${p.folio}? Dejará de consumir el contrato.`)) return;
    this.guardando = true;
    this.subs.add(this.api.cancelar(p.id).subscribe({
      next: () => { this.guardando = false; this.error = null; this.cargarEnCurso(); this.cargarPartidas(null, true); },
      error: e => { this.guardando = false; this.error = this.mensaje(e, 'No fue posible cancelar el pedido.'); this.cdr.markForCheck(); }
    }));
  }

  /** Cancela el pedido que se edita (cambio de estatus; sigue visible en Pedidos como CANCELADO). */
  cancelarEste(): void {
    if (this.id === null || this.guardando || !confirm(`¿Cancelar el pedido ${this.folio}? Dejará de consumir el contrato y ya se podrá hacer otro pedido de él.`)) return;
    this.guardando = true;
    this.subs.add(this.api.cancelar(this.id).subscribe({
      next: () => { this.guardando = false; this.router.navigate(['/contabilidad/pedidos'], { queryParams: { busqueda: this.folio.trim() } }); },
      error: e => { this.guardando = false; this.error = this.mensaje(e, 'No fue posible cancelar el pedido.'); this.cdr.markForCheck(); }
    }));
  }

  /** @param conservar recarga lo ya pedido sin perder lo capturado (después de cancelar otro pedido) */
  private cargarPartidas(d: DetallePedidoGestion | null, conservar = false): void {
    if (!this.contrato) return;
    if (!conservar) this.cargarEnCurso();
    const capturado = new Map(this.filas.map(f => [f.id, f]));
    this.subs.add(this.api.partidas(this.contrato.clave, this.id ?? 0).subscribe({
      next: partidas => {
        const previos = new Map((d?.renglones ?? []).map(r => [r.partidaId, r]));
        this.filas = partidas.map(p => {
          const r = previos.get(p.id);
          const c = conservar ? capturado.get(p.id) : undefined;
          if (c) return { ...p, renglonId: c.renglonId, cantidad: c.cantidad, ordenSuministro: c.ordenSuministro };
          return { ...p, renglonId: r?.id ?? null, cantidad: r?.cantidad ?? null, ordenSuministro: r?.ordenSuministro ?? '' };
        });
        this.ejercicios = [...new Set(partidas.map(p => p.ejercicio).filter((e): e is number => e !== null))].sort();
        if (!conservar) this.ejercicio = this.ejercicioInicial(d);
        const delEjercicio = this.filas.find(f => this.enEjercicio(f) && f.noProcedimiento);
        if (!this.noProcedimiento && delEjercicio) this.noProcedimiento = delEjercicio.noProcedimiento!;
        this.soloElegidas = !!d && this.elegidas.length > 0;
        this.cargando = false;
        this.cdr.markForCheck();
      },
      error: e => { this.error = this.mensaje(e, 'No fue posible cargar las partidas del contrato.'); this.cargando = false; this.cdr.markForCheck(); }
    }));
  }

  /** El del pedido que se edita; si no, el en curso; si el contrato no lo tiene, el más reciente que no pase de hoy. */
  private ejercicioInicial(d: DetallePedidoGestion | null): number | null {
    if (this.ejercicios.length < 2) return null;
    const usado = this.filas.find(f => (f.cantidad ?? 0) > 0)?.ejercicio;
    if (d && usado) return usado;
    if (this.ejercicios.includes(this.anioEnCurso)) return this.anioEnCurso;
    const pasados = this.ejercicios.filter(e => e <= this.anioEnCurso);
    return pasados.length ? pasados[pasados.length - 1] : this.ejercicios[0];
  }

  get plurianual(): boolean { return this.ejercicios.length > 1; }

  private enEjercicio(f: Fila): boolean { return !this.plurianual || f.ejercicio === this.ejercicio; }

  cambiarEjercicio(nuevo: number): void {
    const capturadas = this.elegidas.length;
    if (capturadas && !confirm(`Al cambiar de ejercicio se quitan las ${capturadas} medicinas capturadas del ${this.ejercicio}. ¿Continuar?`)) {
      const anterior = this.ejercicio;
      this.ejercicio = null;
      this.cdr.detectChanges();
      this.ejercicio = anterior;
      this.cdr.markForCheck();
      return;
    }
    this.filas.forEach(f => { if (f.ejercicio !== nuevo) { f.cantidad = null; f.ordenSuministro = ''; } });
    this.ejercicio = nuevo;
    this.cdr.markForCheck();
  }

  get elegidas(): Fila[] { return this.filas.filter(f => this.enEjercicio(f) && (f.cantidad ?? 0) > 0); }

  get filasVisibles(): Fila[] {
    const t = this.filtro.trim().toLowerCase();
    return this.filas.filter(f => this.enEjercicio(f) && (!this.soloElegidas || (f.cantidad ?? 0) > 0)
      && (!t || f.clave.toLowerCase().includes(t) || (f.descripcion ?? '').toLowerCase().includes(t)));
  }

  disponible(f: Fila): number | null { return f.maximo === null ? null : Math.max(f.maximo - (f.pedido ?? 0), 0); }

  importe(f: Fila): number { return (f.cantidad ?? 0) * (f.costo ?? 0); }

  get importeTotal(): number { return this.elegidas.reduce((s, f) => s + this.importe(f), 0); }

  /** Plazo de Farmacia: emisión + 15 días naturales. */
  get limiteSugerido(): string { return this.fechaEmision ? sumarDias(this.fechaEmision, PLAZO_DIAS) : ''; }

  cambiarEmision(valor: string): void {
    this.fechaEmision = valor;
    if (!this.limiteManual && valor) this.fechaEntrega = this.limiteSugerido;
  }

  cambiarLimite(valor: string): void {
    this.fechaEntrega = valor;
    this.limiteManual = !!valor && valor !== this.limiteSugerido;
  }

  restablecerLimite(): void {
    this.fechaEntrega = this.limiteSugerido;
    this.limiteManual = false;
  }

  get consume(): boolean { return this.estatusPedido === 'PENDIENTE' || this.estatusPedido === 'CONCLUIDO'; }

  // ------------------------------------------------------------------ Guardar y baja

  /** Revisa lo evidente antes de enviar; el servidor vuelve a validar todo. */
  private problema(): string | null {
    if (!this.contrato) return 'Elige el contrato de la lista de resultados.';
    if (!this.folio.trim()) return 'Escribe el folio del pedido.';
    if (this.bloqueado) return `El contrato ya tiene el pedido ${this.enCurso[0].folio} en curso. Cancélalo o conclúyelo antes, o guarda este como BORRADOR.`;
    if (!this.fechaEmision) return 'Escribe la fecha de emisión.';
    if (!this.fechaEntrega) return 'Escribe la fecha límite de entrega.';
    if (this.estatusPedido === 'CONCLUIDO' && !this.fechaConclusion) return 'Un pedido CONCLUIDO necesita la fecha de entrega real.';
    if (this.fechaEntrega < this.fechaEmision) return 'La fecha límite de entrega no puede ser anterior a la emisión.';
    const elegidas = this.elegidas;
    if (!elegidas.length) return 'Captura la cantidad de al menos una medicina.';
    const medicinas = new Set<string>();
    for (const f of elegidas) {
      if (medicinas.has(f.clave)) return `La medicina ${f.clave} está en dos ejercicios: un pedido no repite medicina.`;
      medicinas.add(f.clave);
      if (!Number.isInteger(f.cantidad)) return `La cantidad de ${f.clave} debe ser un número entero.`;
      const disp = this.disponible(f);
      if (this.consume && disp !== null && (f.cantidad ?? 0) > disp) return `La cantidad de ${f.clave} pasa lo disponible en el contrato (${disp}).`;
    }
    return null;
  }

  guardar(): void {
    if (this.guardando) return;
    const p = this.problema();
    if (p) { this.error = p; return; }
    const cuerpo: PedidoCompleto = {
      contratoClave: this.contrato!.clave, folio: this.folio.trim(), noProcedimiento: this.noProcedimiento.trim() || null,
      estatus: this.estatusPedido, fechaEmision: this.fechaEmision || null, fechaRequerida: null,
      fechaEntrega: this.fechaEntrega || null, fechaConclusion: this.estatusPedido === 'CONCLUIDO' ? this.fechaConclusion || null : null,
      proyecto: this.proyecto.trim() || null, tipoLicitacion: this.tipoLicitacion.trim() || null,
      renglones: this.elegidas.map(f => ({ id: f.renglonId, partidaId: f.id, cantidad: f.cantidad!,
        ordenSuministro: f.ordenSuministro.trim() || null }))
    };
    this.guardando = true;
    this.error = null;
    const peticion: Observable<unknown> = this.id === null ? this.api.crear(cuerpo) : this.api.actualizar(this.id, cuerpo);
    this.subs.add(peticion.subscribe({
      next: res => {
        this.guardando = false;
        this.router.navigate(['/contabilidad/pedidos'], { queryParams: { busqueda: (res as DetallePedidoGestion).folio ?? this.folio.trim() } });
      },
      error: e => { this.guardando = false; this.error = this.mensaje(e, 'No fue posible guardar el pedido.'); this.cdr.markForCheck(); }
    }));
  }

  darDeBaja(): void {
    if (this.id === null || this.guardando || !confirm(`¿Dar de baja el pedido ${this.folio}? Ya no contará en el contrato ni en las sanciones.`)) return;
    this.guardando = true;
    this.subs.add(this.api.baja(this.id).subscribe({
      next: () => { this.guardando = false; this.router.navigate(['/contabilidad/pedidos']); },
      error: e => { this.guardando = false; this.error = this.mensaje(e, 'No fue posible dar de baja el pedido.'); this.cdr.markForCheck(); }
    }));
  }

  private mensaje(e: { error?: { mensaje?: string } }, porOmision: string): string {
    return e?.error?.mensaje || porOmision;
  }
}
