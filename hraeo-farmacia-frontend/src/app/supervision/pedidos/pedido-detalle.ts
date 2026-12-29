import { RouterLink } from '@angular/router';
import { Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { ArticuloPedido, PedidoItem, PedidosApi } from './pedidos-api';
import {
  cantidad, caducidadTexto, dinero, fechaTexto, nombreProveedor, semaforo, textoSemaforo, totalSancion,
} from './pedidos-utilidades';

/** Detalle de un pedido: datos de Intelisis, su sanción y las medicinas con lo recibido y los lotes de cada entrada. */
@Component({
  selector: 'app-pedido-detalle',
  imports: [RouterLink],
  styleUrls: ['../../almacen/recepcion-almacen/recepcion-comun.css', '../../almacen/despacho/despacho-comun.css', '../reportes/reportes.css', './pedidos.css'],
  template: `
    @let p = pedido();
    <section class="card" id="detalle-pedido">
      <div class="card-heading">
        <div>
          <p class="eyebrow">Partida 25301 · Medicinas y productos farmacéuticos</p>
          <h2>Pedido {{ p.folio || p.id }}</h2>
        </div>
        <div>
          <!-- Pedido propio (capturado en la plataforma, id desde 1,000,000,000): se puede editar. -->
          @if (p.id >= 1000000000) { <a class="link-button" [routerLink]="['/contabilidad/pedidos', p.id, 'editar']">Editar</a> }
          <button type="button" class="link-button" (click)="cerrar.emit()">Cerrar</button>
        </div>
      </div>

      <dl class="datos">
        <div><dt>Proveedor</dt><dd>{{ proveedor() || '—' }}@if (p.proveedorNombre) { <span class="tenue mono"> · {{ p.proveedor }}</span> }</dd></div>
        <div><dt>Contrato interno</dt><dd class="mono">{{ p.noContratoInterno || 'N/A' }}</dd></div>
        <div><dt>No. procedimiento</dt><dd class="mono">{{ p.noProcedimiento || '—' }}</dd></div>
        <div><dt>Tipo de licitación</dt><dd>{{ p.tipoLicitacion || '—' }}</dd></div>
        <div><dt>Proyecto</dt><dd>{{ p.proyecto || '—' }}</dd></div>
        <div><dt>Fecha requerida</dt><dd>{{ fecha(p.fechaRequerida) || '—' }}</dd></div>
        <div><dt>Fecha límite de entrega</dt><dd><strong>{{ fecha(p.fechaEntrega) || '—' }}</strong></dd></div>
        <div><dt>Fecha real de entrega</dt><dd>{{ fecha(p.fechaRealEntrega) || 'Aún no se recibe completo' }}</dd></div>
        <div><dt>Estatus</dt><dd><span class="chip-semaforo" [class]="'chip-semaforo ' + color()">{{ p.estatus || 'Sin estatus' }} · {{ estado() }}</span></dd></div>
        @if (p.importe !== null) { <div><dt>Importe total</dt><dd><strong>{{ dinero(p.importe) }}</strong></dd></div> }
        @if (p.sancion; as s) {
          <div>
            <dt>Sanciones</dt>
            <dd>
              <strong class="alerta">{{ dinero(total()) }}</strong>
              <span class="tenue"> · {{ s.diasAtraso }} {{ s.diasAtraso === 1 ? 'día' : 'días' }} de atraso{{ s.enCurso ? ' · en curso' : '' }}</span>
              <button type="button" class="link-button" (click)="verSanciones.emit(p)">Ver detalle</button>
            </dd>
          </div>
        }
      </dl>

      <h3>Medicinas @if (!cargando() && !error()) { <span class="tenue">({{ articulos().length }})</span> }</h3>
      @if (cargando()) { <p class="hint">Cargando medicinas…</p> }
      @if (error()) { <div class="message error">{{ error() }}</div> }
      @if (!cargando() && !error()) {
        <div class="table-wrap">
          <table class="tabla-medicinas">
            <thead>
              <tr>
                <th></th><th>Clave</th><th>Clave CUCoP</th><th>Descripción</th><th>Orden de suministro</th><th>Unidad</th>
                <th class="number">Pedida</th><th class="number">Recibida</th><th>Llegó</th><th class="number">Costo unit.</th>
                <th class="number">Importe</th>
              </tr>
            </thead>
            <tbody>
              @for (a of articulos(); track $index; let i = $index) {
                <tr [class.abierta]="abiertos().has(i)">
                  <td>
                    @if (a.lotes.length) {
                      <button type="button" class="chip-lotes" (click)="alternar(i)" [title]="abiertos().has(i) ? 'Ocultar lotes' : 'Ver lotes'">
                        {{ abiertos().has(i) ? '▾' : '▸' }} {{ a.lotes.length }}
                      </button>
                    }
                  </td>
                  <td class="mono">{{ a.articulo }}</td>
                  <td class="mono">{{ a.claveCucop || '—' }}</td>
                  <td class="descripcion">{{ a.descripcion || '—' }}</td>
                  <td class="mono">{{ a.ordenSuministro?.trim() || '—' }}</td>
                  <td>{{ a.unidad || '—' }}</td>
                  <td class="number">{{ cantidad(a.cantidad) }}</td>
                  <td class="number">
                    <span [class.completo]="porcentaje(a) >= 100" [class.parcial]="porcentaje(a) < 100">{{ cantidad(a.cantidadRecibida) }}</span>
                    <div class="recibido-barra"><span [style.width.%]="porcentaje(a)"></span></div>
                  </td>
                  <td>{{ fecha(a.fechaRecepcion) || '—' }}</td>
                  <td class="number">{{ dinero(a.costo) }}</td>
                  <td class="number"><strong>{{ dinero(a.importe) }}</strong></td>
                </tr>
                @if (abiertos().has(i)) {
                  <tr class="fila-lotes">
                    <td></td>
                    <td colspan="10">
                      <table>
                        <thead><tr><th>Lote</th><th class="number">Cantidad</th><th>Caducidad</th><th>Elaboración</th><th>Entrada</th><th>Recibido</th></tr></thead>
                        <tbody>
                          @for (l of a.lotes; track $index) {
                            <tr>
                              <td class="mono">{{ l.lote || '—' }}</td>
                              <td class="number">{{ cantidad(l.cantidad) }}</td>
                              <td>{{ caducidad(l.fechaCaducidad) }}</td>
                              <td>{{ fecha(l.fechaElaboracion) || '—' }}</td>
                              <td>{{ l.entrada }}</td>
                              <td>{{ fecha(l.fechaRecepcion) || '—' }}</td>
                            </tr>
                          }
                        </tbody>
                      </table>
                    </td>
                  </tr>
                }
              } @empty {
                <tr><td colspan="11" class="empty">Este pedido no tiene renglones.</td></tr>
              }
            </tbody>
          </table>
        </div>
        <p class="hint">Recibida: entradas concluidas en Intelisis aplicadas a este pedido (de cualquier almacén). Los lotes salen de
          esas mismas entradas; las de tipo Gasto no registran lote.</p>
      }
    </section>
  `,
})
export class PedidoDetalle {
  private readonly api = inject(PedidosApi);

  readonly pedido = input.required<PedidoItem>();
  readonly cerrar = output<void>();
  readonly verSanciones = output<PedidoItem>();

  readonly articulos = signal<ArticuloPedido[]>([]);
  readonly cargando = signal(false);
  readonly error = signal('');
  readonly abiertos = signal<Set<number>>(new Set());

  readonly fecha = fechaTexto;
  readonly dinero = dinero;
  readonly cantidad = cantidad;
  readonly caducidad = caducidadTexto;
  readonly proveedor = computed(() => nombreProveedor(this.pedido()));
  readonly color = computed(() => semaforo(this.pedido()));
  readonly estado = computed(() => textoSemaforo(this.pedido()));
  readonly total = computed(() => totalSancion(this.pedido()));

  constructor() {
    effect(() => {
      const id = this.pedido().id;
      untracked(() => this.cargar(id));
    });
  }

  alternar(i: number): void {
    const nuevos = new Set(this.abiertos());
    if (nuevos.has(i)) nuevos.delete(i);
    else nuevos.add(i);
    this.abiertos.set(nuevos);
  }

  porcentaje(a: ArticuloPedido): number {
    if (!a.cantidad) return 0;
    return Math.min(100, (a.cantidadRecibida / a.cantidad) * 100);
  }

  private cargar(id: number): void {
    this.articulos.set([]);
    this.abiertos.set(new Set());
    this.error.set('');
    this.cargando.set(true);
    this.api.get<ArticuloPedido[]>(`${id}/articulos`).subscribe({
      next: (l) => { if (this.pedido().id === id) { this.articulos.set(l); this.cargando.set(false); } },
      error: (e) => {
        if (this.pedido().id !== id) return;
        this.error.set(e?.error?.mensaje ?? 'No se pudieron consultar las medicinas del pedido.');
        this.cargando.set(false);
      },
    });
  }
}
