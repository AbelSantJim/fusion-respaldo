import { ChangeDetectorRef, Component, OnDestroy, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { Subscription } from 'rxjs';
import { RescisionService } from './rescision.service';
import {
  ContratoFaltas, ESTATUS_RESCISION, EstadoContrato, Rescision, RescisionResumen
} from './rescision.models';
import { PaginacionComponent } from '../seguimiento/comun/paginacion/paginacion.component';
import { AYUDA_FECHA_LIMITE, fechaTexto, mensajeError } from '../seguimiento/seguimiento-utilidades';
import { EvidenciaContratoComponent } from './evidencia-contrato/evidencia-contrato.component';
import { IniciarRescisionComponent } from './iniciar-rescision/iniciar-rescision.component';
import { DetalleRescisionComponent } from './detalle-rescision/detalle-rescision.component';

type Pestana = 'CONTRATOS' | 'RESCISIONES';

/**
 * Rescisión de contratos (Farmacia, 17/12/2026). Pantalla aparte para no cargar de botones los módulos ya hechos.
 * - «Contratos y faltas»: cada contrato con sus órdenes entregadas tarde, las que nunca se confirmaron y sus sanciones
 *   (en tránsito o concluidas). Con 3 faltas amerita rescisión. Clic en la fila: la evidencia, con ligas al pedido y a
 *   la sanción en otra pestaña.
 * - «Rescisiones activas»: los trámites iniciados; clic en la fila: en qué paso va.
 * - Botón rojo «Rescindir contrato»: pide el número de contrato y si está formalizado, y advierte antes de iniciar.
 * Llegada desde el correo: ?contrato=<número> filtra la búsqueda.
 */
@Component({
  selector: 'app-rescision-contratos',
  standalone: true,
  imports: [CommonModule, FormsModule, PaginacionComponent, EvidenciaContratoComponent, IniciarRescisionComponent,
    DetalleRescisionComponent],
  templateUrl: './rescision-contratos.component.html',
  styleUrl: './rescision-contratos.component.scss'
})
export class RescisionContratosComponent implements OnInit, OnDestroy {
  readonly ayudaFechaLimite = AYUDA_FECHA_LIMITE;
  private readonly servicio = inject(RescisionService);
  private readonly cdr = inject(ChangeDetectorRef);
  private readonly ruta = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private sub?: Subscription;

  readonly fechaTexto = fechaTexto;
  readonly estatus = ESTATUS_RESCISION;

  pestana: Pestana = 'CONTRATOS';
  /** Filtros en borrador: solo se aplican con Buscar. */
  contrato = '';
  proveedor = '';
  private aplicado = { contrato: '', proveedor: '' };
  incluirConcluidas = false;

  pagina = 1;
  porPagina = 25;
  total = 0;
  contratos: ContratoFaltas[] = [];
  rescisiones: RescisionResumen[] = [];
  cargando = false;
  error: string | null = null;
  aviso: string | null = null;

  /** Modales abiertos. */
  evidenciaDe: string | null = null;
  iniciando = false;
  iniciarCon: ContratoFaltas | null = null;
  detalleDe: number | null = null;

  ngOnInit(): void {
    const params = this.ruta.snapshot.queryParamMap;
    const contrato = params.get('contrato');
    if (contrato) {
      this.contrato = contrato;
      this.aplicado.contrato = contrato;
    }
    const rescision = Number(params.get('rescision'));
    if (rescision) {
      this.pestana = 'RESCISIONES';
      this.detalleDe = rescision;
    }
    if (contrato || rescision) {
      this.router.navigate([], { relativeTo: this.ruta, queryParams: {}, replaceUrl: true });
    }
    this.cargar();
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
  }

  elegir(pestana: Pestana): void {
    if (this.pestana === pestana) return;
    this.pestana = pestana;
    this.pagina = 1;
    this.cargar();
  }

  buscar(): void {
    this.aplicado = { contrato: this.contrato, proveedor: this.proveedor };
    this.pagina = 1;
    this.cargar();
  }

  limpiar(): void {
    this.contrato = '';
    this.proveedor = '';
    this.buscar();
  }

  get hayFiltro(): boolean {
    return !!(this.aplicado.contrato.trim() || this.aplicado.proveedor.trim());
  }

  cambiarConcluidas(): void {
    this.pagina = 1;
    this.cargar();
  }

  cambiarPagina(pagina: number): void {
    this.pagina = pagina;
    this.cargar();
  }

  cambiarPorPagina(porPagina: number): void {
    this.porPagina = porPagina;
    this.pagina = 1;
    this.cargar();
  }

  estadoTexto(estado: EstadoContrato): string {
    return estado === 'SIN_RESCISION' ? 'Sin rescisión' : this.estatus[estado].etiqueta;
  }

  estadoBadge(estado: EstadoContrato): string {
    return estado === 'SIN_RESCISION' ? 'badge-gray' : this.estatus[estado].badge;
  }

  abrirIniciar(contrato: ContratoFaltas | null): void {
    this.iniciarCon = contrato;
    this.evidenciaDe = null;
    this.iniciando = true;
  }

  verRescision(id: number): void {
    this.evidenciaDe = null;
    this.detalleDe = id;
  }

  iniciada(r: Rescision): void {
    this.iniciando = false;
    this.aviso = `Se inició la rescisión ${r.resumen.folio} del contrato ${r.resumen.contrato ?? ''}. `
      + 'Sigue: Farmacia elabora su oficio.';
    this.pestana = 'RESCISIONES';
    this.incluirConcluidas = false;
    this.pagina = 1;
    this.detalleDe = r.resumen.id;
    this.cargar();
  }

  private cargar(): void {
    this.sub?.unsubscribe();
    this.cargando = true;
    this.error = null;
    const { contrato, proveedor } = this.aplicado;
    const error = (e: HttpErrorResponse) => {
      this.error = mensajeError(e, 'No se pudo consultar la información.');
      this.cargando = false;
      this.cdr.markForCheck();
    };
    if (this.pestana === 'CONTRATOS') {
      this.sub = this.servicio.getContratos(contrato, proveedor, this.pagina - 1, this.porPagina).subscribe({
        next: p => {
          this.contratos = p.contenido;
          this.total = p.totalElementos;
          this.cargando = false;
          this.cdr.markForCheck();
        },
        error
      });
      return;
    }
    this.sub = this.servicio.getRescisiones(!this.incluirConcluidas, contrato, proveedor, this.pagina - 1, this.porPagina)
      .subscribe({
        next: p => {
          this.rescisiones = p.contenido;
          this.total = p.totalElementos;
          this.cargando = false;
          this.cdr.markForCheck();
        },
        error
      });
  }

  /** Tras registrar un paso o cancelar en el modal: refresca la lista sin cerrarlo. */
  recargar(): void {
    this.cargar();
  }
}
