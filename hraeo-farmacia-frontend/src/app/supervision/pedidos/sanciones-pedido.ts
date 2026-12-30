import { Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { Columna, Fila, TablaReporte } from '../reportes/tabla-reporte';
import { PedidoConPena, PedidosApi, SancionDia, SancionPedido } from './pedidos-api';
import { cantidad, dinero, fechaTexto } from './pedidos-utilidades';
import { AYUDA_FECHA_LIMITE } from '../seguimiento/seguimiento-utilidades';

const DIAS_SEMANA = ['dom', 'lun', 'mar', 'mié', 'jue', 'vie', 'sáb'];
const pesos = (v: number | null | undefined): number | null => (v === null || v === undefined ? null : Math.round(v * 100) / 100);

/**
 * Sanciones de un pedido (GET /api/supervision/pedidos/{id}/sanciones), igual que el modal de SIGEPA: totales, garantía
 * del contrato, resumen por clave y desglose día por día. Solo informa: la plataforma no aplica ni descuenta nada.
 */
@Component({
  selector: 'app-sanciones-pedido',
  imports: [TablaReporte],
  styleUrls: ['../../almacen/recepcion-almacen/recepcion-comun.css', '../../almacen/despacho/despacho-comun.css', '../reportes/reportes.css', './pedidos.css'],
  template: `
    <section class="card" id="sanciones-pedido">
      <div class="card-heading">
        <div>
          <p class="eyebrow">Pena convencional y deducciones · solo informativo</p>
          <h2>
            @if (historial().length) {
              <button type="button" class="link-button" (click)="volver()">← {{ historial()[historial().length - 1].folio }}</button>
            }
            Sanciones · Pedido {{ folioActual() || sancion()?.folio }}
          </h2>
        </div>
        <button type="button" class="link-button" (click)="cerrar.emit()">Cerrar</button>
      </div>

      @if (cargando()) { <p class="hint">Calculando sanciones…</p> }
      @if (error()) { <div class="message error">{{ error() }}</div> }

      @if (sancion(); as s) {
        @if (!s.aplica) {
          <div class="message">{{ s.motivo }}</div>
        } @else {
          <p class="periodo">
            <span class="ayuda-hover" [title]="ayudaFechaLimite">Fecha límite</span>&nbsp;<strong>{{ fecha(s.fechaEntrega) }}</strong>
            @if (s.limiteErp && s.limiteErp !== s.fechaEntrega) { <span class="tenue">· en Intelisis {{ fecha(s.limiteErp) }}</span> }
            · contado del <strong>{{ fecha(s.dias[0]?.fecha) }}</strong> al <strong>{{ fecha(s.fechaCorte) }}</strong>
            @if (s.enCurso) { <span class="chip-estado en-curso">en curso</span> }
          </p>
          <div class="tarjetas">
            <div class="tarjeta">
              <span class="etiqueta">Días de atraso</span>
              <span class="valor">{{ s.diasAtraso }}</span>
              <span class="nota">{{ s.diasHabiles }} hábiles · se cobran hasta {{ s.diasMaximos }}</span>
            </div>
            <div class="tarjeta">
              <span class="etiqueta">Pena convencional</span>
              <span class="valor">{{ dinero(s.totalPena) }}</span>
              <span class="nota">{{ s.porcentajePena }} % diario del valor no entregado · días naturales</span>
            </div>
            <div class="tarjeta">
              <span class="etiqueta">Deducciones</span>
              <span class="valor">{{ dinero(s.totalDeduccion) }}</span>
              <span class="nota">{{ s.porcentajeDeduccion }} % de lo que faltaba al decidir la orden (sin decisión: de lo que falta hoy)</span>
            </div>
          </div>
        }

        @if (s.garantia; as g) {
          <h3>Garantía de cumplimiento <span class="tenue">· contrato Intelisis {{ g.folio || '—' }}{{ g.tipo ? ' · ' + g.tipo : '' }}</span></h3>
          <div class="garantia">
            <div class="garantia-montos">
              <div><span class="etiqueta">Monto del contrato (sin IVA)</span><strong>{{ dinero(g.montoContrato) }}</strong></div>
              <div><span class="etiqueta">Garantía en Intelisis</span><strong [class.alerta]="!g.cumpleRegla">{{ dinero(g.montoGarantia) }}</strong></div>
              <div><span class="etiqueta">{{ g.porcentajeGarantia }} % del contrato (calculado)</span><strong>{{ dinero(g.garantiaCalculada) }}</strong></div>
            </div>
            @if (!g.cumpleRegla) {
              <div class="message warning">La garantía capturada en Intelisis no corresponde al {{ g.porcentajeGarantia }} % del monto del
                contrato. <strong>Revise el monto de la garantía</strong> antes de usarlo como tope.</div>
            }
            <p class="tope">
              Pena convencional acumulada del contrato: <strong>{{ dinero(g.penaContrato) }}</strong>
              @if (g.porcentajeUsado !== null) { · {{ porcentaje(g.porcentajeUsado) }} de la garantía en Intelisis }
              <span class="tenue"> · suma de {{ g.pedidosConPena }} {{ g.pedidosConPena === 1 ? 'pedido' : 'pedidos' }}:</span>
            </p>
            <div class="pedidos-contrato">
              @for (p of g.pedidos; track p.id) {
                <button type="button" class="chip-pedido" [class.actual]="p.id === actualId()" [disabled]="p.id === actualId()"
                  [title]="p.id === actualId() ? 'Este pedido' : 'Ver sanciones del pedido ' + (p.folio || '') + ' · ' + p.diasAtraso + ' días de atraso'"
                  (click)="irAPedido(p)">{{ p.folio || p.id }} · {{ dinero(p.pena) }}</button>
              }
            </div>
            <div class="barra"><div class="barra-uso" [class.excede]="g.excedeGarantia" [style.width.%]="ancho(g.porcentajeUsado)"></div></div>
            @if (g.excedeGarantia) {
              <div class="message error">La pena acumulada excede la garantía de cumplimiento. Por norma, la pena convencional no puede
                exceder la garantía (sin IVA); los montos se muestran completos para que el área decida.</div>
            }
          </div>
        } @else if (s.aplica) {
          <div class="message">El pedido no está ligado a una garantía de cumplimiento en Intelisis.</div>
        }

        @if (s.aplica) {
          <h3>Por clave</h3>
          <app-tabla-reporte [id]="'pedido-sanciones-clave'" [titulo]="'Sanciones por clave · Pedido ' + (s.folio || s.pedidoId)"
            [columnas]="columnasClave" [filas]="filasClave()" />

          <h3>Desglose por día <span class="tenue">(clic en un día para ver el cálculo por clave)</span></h3>
          <div class="table-wrap">
            <table class="tabla-dias">
              <thead>
                <tr><th>Día</th><th>Fecha</th><th class="number">Claves que llegaron tarde</th><th class="number">Valor que llegó tarde</th>
                  <th class="number">Pena {{ s.porcentajePena }} %</th><th class="number">Acumulado</th></tr>
              </thead>
              <tbody>
                @for (d of s.dias; track d.numero) {
                  <tr class="fila-dia" [class.inhabil]="!d.habil" (click)="alternar(d)">
                    <td>{{ abiertos().has(d.numero) ? '▾' : '▸' }} {{ d.numero }}</td>
                    <td>{{ fecha(d.fecha) }} <span class="tenue">{{ diaSemana(d.fecha) }}</span>
                      @if (!d.habil) { <span class="chip-estado">inhábil</span> }</td>
                    <td class="number">{{ d.clavesPendientes }}</td>
                    <td class="number">{{ dinero(d.valorNoEntregado) }}</td>
                    <td class="number">{{ dinero(d.pena) }}</td>
                    <td class="number"><strong>{{ dinero(d.penaAcumulada) }}</strong></td>
                  </tr>
                  @if (abiertos().has(d.numero)) {
                    <tr class="fila-claves">
                      <td colspan="6">
                        <table>
                          <thead><tr><th>Clave</th><th class="number">Llegó tarde</th><th class="number">Valor que llegó tarde</th>
                            <th class="number">Pena ({{ s.porcentajePena }} % × valor)</th></tr></thead>
                          <tbody>
                            @for (c of d.claves; track c.clave) {
                              <tr><td class="mono">{{ c.clave }}</td><td class="number">{{ cantidad(c.cantidadPendiente) }}</td>
                                <td class="number">{{ dinero(c.valorPendiente) }}</td><td class="number">{{ dinero(c.pena) }}</td></tr>
                            }
                          </tbody>
                        </table>
                      </td>
                    </tr>
                  }
                }
              </tbody>
              <tfoot><tr><td colspan="4"><strong>Total pena</strong></td><td class="number"><strong>{{ dinero(s.totalPena) }}</strong></td>
                <td class="number"><strong>{{ dinero(s.totalPena) }}</strong></td></tr></tfoot>
            </table>
          </div>
          <p class="hint">La pena es solo de lo que llegó tarde: cada día de atraso cuenta lo que faltaba al empezar el día y llegó ese día o
            después (lo que llega en la prórroga cuenta todos los días). Lo que nunca llega no lleva pena: lleva deductiva. Importes sin IVA, redondeados a centavos por clave y día.</p>

          <details class="exportar">
            <summary>Desglose diario por clave para exportar (Excel, PDF o CSV)</summary>
            <app-tabla-reporte [id]="'pedido-sanciones-dia'" [titulo]="'Desglose de sanciones · Pedido ' + (s.folio || s.pedidoId)"
              [periodo]="fecha(s.dias[0]?.fecha) + ' a ' + fecha(s.fechaCorte)" [columnas]="columnasDia()" [filas]="filasDia()" />
          </details>
        }
      }
    </section>
  `,
})
export class SancionesPedido {
  private readonly api = inject(PedidosApi);

  readonly ayudaFechaLimite = AYUDA_FECHA_LIMITE;
  readonly pedidoId = input.required<number>();
  readonly folio = input<string | null>(null);
  readonly cerrar = output<void>();

  readonly actualId = signal(0);
  readonly folioActual = signal<string | null>(null);
  readonly historial = signal<{ id: number; folio: string | null }[]>([]);
  readonly sancion = signal<SancionPedido | null>(null);
  readonly cargando = signal(false);
  readonly error = signal('');
  readonly abiertos = signal<Set<number>>(new Set());

  readonly fecha = fechaTexto;
  readonly dinero = dinero;
  readonly cantidad = cantidad;

  readonly columnasClave: Columna[] = [
    { id: 'clave', titulo: 'Clave' },
    { id: 'descripcion', titulo: 'Descripción' },
    { id: 'cantidad', titulo: 'Pedida', numero: true },
    { id: 'recibida', titulo: 'Recibida', numero: true },
    { id: 'ultimaRecepcion', titulo: 'Última recepción' },
    { id: 'pendiente', titulo: 'Pendiente al corte', numero: true },
    { id: 'costo', titulo: 'Costo unit. ($)' },
    { id: 'maximo', titulo: 'Monto máx. adjudicado ($)' },
    { id: 'deduccionDiaria', titulo: 'Deducción diaria ($)' },
    { id: 'dias', titulo: 'Días pena / ded.' },
    { id: 'pena', titulo: 'Pena ($)', numero: true },
    { id: 'deduccion', titulo: 'Deducción ($)', numero: true },
  ];
  readonly filasClave = computed<Fila[]>(() => (this.sancion()?.claves ?? []).map((c) => ({
    clave: c.clave, descripcion: c.descripcion, cantidad: c.cantidad, recibida: c.recibida,
    ultimaRecepcion: fechaTexto(c.ultimaRecepcion), pendiente: c.pendienteAlCorte, costo: dinero(c.costo),
    maximo: c.montoMaximoAdjudicado === null ? 'Sin bolsa' : dinero(c.montoMaximoAdjudicado),
    deduccionDiaria: c.deduccionDiaria === null ? '—' : dinero(c.deduccionDiaria),
    dias: `${c.diasConPena} / ${c.diasConDeduccion}`, pena: pesos(c.totalPena), deduccion: pesos(c.totalDeduccion),
  })));
  readonly columnasDia = computed<Columna[]>(() => {
    const s = this.sancion();
    return [
      { id: 'dia', titulo: 'Día de atraso' },
      { id: 'fecha', titulo: 'Fecha' },
      { id: 'habil', titulo: 'Hábil' },
      { id: 'clave', titulo: 'Clave' },
      { id: 'pendiente', titulo: 'Cantidad pendiente', numero: true },
      { id: 'valor', titulo: 'Valor que llegó tarde ($)', numero: true },
      { id: 'pena', titulo: `Pena convencional (${s?.porcentajePena ?? ''} %) ($)`, numero: true },
      { id: 'deduccion', titulo: `Deducción (${s?.porcentajeDeduccion ?? ''} %) ($)`, numero: true },
    ];
  });
  readonly filasDia = computed<Fila[]>(() => (this.sancion()?.dias ?? []).flatMap((d) => d.claves.map((c) => ({
    dia: String(d.numero), fecha: fechaTexto(d.fecha), habil: d.habil ? 'Sí' : 'No', clave: c.clave,
    pendiente: c.cantidadPendiente, valor: pesos(c.valorPendiente), pena: pesos(c.pena), deduccion: pesos(c.deduccion),
  }))));

  constructor() {
    effect(() => {
      const id = this.pedidoId();
      const folio = this.folio();
      untracked(() => {
        this.historial.set([]);
        this.abrir(id, folio);
      });
    });
  }

  irAPedido(p: PedidoConPena): void {
    if (p.id === this.actualId()) return;
    this.historial.update((h) => [...h, { id: this.actualId(), folio: this.folioActual() ?? this.sancion()?.folio ?? null }]);
    this.abrir(p.id, p.folio);
  }

  volver(): void {
    const h = [...this.historial()];
    const anterior = h.pop();
    if (!anterior) return;
    this.historial.set(h);
    this.abrir(anterior.id, anterior.folio);
  }

  alternar(d: SancionDia): void {
    const nuevos = new Set(this.abiertos());
    if (nuevos.has(d.numero)) nuevos.delete(d.numero);
    else nuevos.add(d.numero);
    this.abiertos.set(nuevos);
  }

  diaSemana(fecha: string): string {
    const [anio, mes, dia] = fecha.split('-').map(Number);
    return DIAS_SEMANA[new Date(anio, mes - 1, dia).getDay()];
  }

  ancho(porcentaje: number | null): number {
    return Math.min(100, Math.max(0, porcentaje ?? 0));
  }

  porcentaje(v: number): string {
    return `${v.toLocaleString('es-MX', { maximumFractionDigits: 2 })} %`;
  }

  private abrir(id: number, folio: string | null): void {
    this.actualId.set(id);
    this.folioActual.set(folio);
    this.sancion.set(null);
    this.error.set('');
    this.abiertos.set(new Set());
    this.cargando.set(true);
    this.api.get<SancionPedido>(`${id}/sanciones`).subscribe({
      next: (s) => { if (this.actualId() === id) { this.sancion.set(s); this.cargando.set(false); } },
      error: (e) => {
        if (this.actualId() !== id) return;
        this.error.set(e?.error?.mensaje ?? 'No se pudieron calcular las sanciones del pedido.');
        this.cargando.set(false);
      },
    });
  }
}
