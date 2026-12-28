import { ChangeDetectorRef, Component, OnDestroy, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { Subscription } from 'rxjs';
import { RecursosMaterialesService } from '../../seguimiento/recursos-materiales.service';
import { EtapaSancion, ExpedienteResumen, TIPOS_OFICIO, etapaInfo } from '../../seguimiento/seguimiento.models';
import { PaginacionComponent } from '../../seguimiento/comun/paginacion/paginacion.component';
import { dinero, fechaTexto, mensajeError, registroTexto } from '../../seguimiento/seguimiento-utilidades';

/** Lo que le toca hacer a Recursos Materiales según el paso en que va el expediente. */
export const TOCA_A_RM: Partial<Record<EtapaSancion, string>> = {
  ENVIADO_RM: 'Confirmar que recibió el oficio',
  RECIBIDO_RM: 'Registrar su oficio para el proveedor',
  OFICIO_RM: 'Confirmar que lo hizo llegar al proveedor',
  NOTIFICADA: 'Registrar si el proveedor pagó'
};

/** Grupos de «En proceso», en el orden del proceso: uno por lo que le toca hacer a RM. */
const ETAPAS_EN_PROCESO: EtapaSancion[] = ['ENVIADO_RM', 'RECIBIDO_RM', 'OFICIO_RM', 'NOTIFICADA'];

interface Grupo {
  etapa: EtapaSancion;
  titulo: string;
  expedientes: ExpedienteResumen[];
}

/**
 * Bandeja de Recursos Materiales: las sanciones que Farmacia le envió y lo que falta confirmar en cada una. Es una
 * pantalla aparte, sin menú: desde aquí solo se abre el expediente de cada sanción.
 *
 * «En proceso» se agrupa por lo que le toca hacer a RM (todas las sanciones, sin paginar: son pocas a la vez); cada
 * sanción es una fila de una línea y sus datos se despliegan con la flecha. «Concluidas» crece con el tiempo: va
 * paginada, con las mismas filas.
 */
@Component({
  selector: 'app-bandeja-rm',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, PaginacionComponent],
  templateUrl: './bandeja-rm.component.html',
  styleUrl: '../recursos-materiales.scss'
})
export class BandejaRmComponent implements OnInit, OnDestroy {
  private readonly servicio = inject(RecursosMaterialesService);
  private readonly cdr = inject(ChangeDetectorRef);
  private sub?: Subscription;

  readonly dinero = dinero;
  readonly fechaTexto = fechaTexto;
  readonly registroTexto = registroTexto;
  readonly etapaInfo = etapaInfo;
  readonly toca = TOCA_A_RM;

  concluidas = false;
  busqueda = '';
  pagina = 1;
  porPagina = 25;
  expedientes: ExpedienteResumen[] = [];
  total = 0;
  grupos: Grupo[] = [];
  cargando = false;
  error: string | null = null;

  /** Filas desplegadas (id del expediente) y grupos plegados (etapa). */
  private abiertos = new Set<number>();
  private plegados = new Set<EtapaSancion>();

  ngOnInit(): void {
    this.cargar();
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
  }

  elegir(concluidas: boolean): void {
    this.concluidas = concluidas;
    this.pagina = 1;
    this.abiertos.clear();
    this.cargar();
  }

  buscar(): void {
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

  abierto(x: ExpedienteResumen): boolean {
    return this.abiertos.has(x.id);
  }

  alternar(x: ExpedienteResumen): void {
    if (!this.abiertos.delete(x.id)) this.abiertos.add(x.id);
  }

  plegado(g: Grupo): boolean {
    return this.plegados.has(g.etapa);
  }

  alternarGrupo(g: Grupo): void {
    if (!this.plegados.delete(g.etapa)) this.plegados.add(g.etapa);
  }

  /** Cuántas sanciones esperan a RM en total (encabezado de «En proceso»). */
  get pendientes(): number {
    return this.grupos.reduce((suma, g) => suma + g.expedientes.length, 0);
  }

  /** «hoy», «hace 1 día», «hace N días»: desde el último paso registrado. */
  espera(x: ExpedienteResumen): string {
    return x.diasEnEtapa === 0 ? 'hoy' : `hace ${x.diasEnEtapa} ${x.diasEnEtapa === 1 ? 'día' : 'días'}`;
  }

  tipoTexto(x: ExpedienteResumen): string {
    return TIPOS_OFICIO[x.tipo];
  }

  /** La orden de suministro del oficio: cancelación = las canceladas; pena sin orden = todo el pedido. */
  orden(x: ExpedienteResumen): string {
    return x.tipo === 'CANCELACION' ? 'Las órdenes canceladas' : x.ordenSuministro || 'Todo el pedido';
  }

  private cargar(): void {
    this.sub?.unsubscribe();
    this.cargando = true;
    this.error = null;
    const error = (e: HttpErrorResponse) => {
      this.error = mensajeError(e, 'No se pudieron consultar las sanciones.');
      this.cargando = false;
      this.cdr.markForCheck();
    };
    if (!this.concluidas) {
      this.sub = this.servicio.getTodosLosExpedientes(false, this.busqueda).subscribe({
        next: lista => {
          this.grupos = ETAPAS_EN_PROCESO.map(etapa => ({
            etapa, titulo: TOCA_A_RM[etapa]!, expedientes: lista.filter(x => x.etapa === etapa)
          }));
          this.cargando = false;
          this.cdr.markForCheck();
        },
        error
      });
      return;
    }
    this.sub = this.servicio.getExpedientes(true, this.busqueda, this.pagina - 1, this.porPagina).subscribe({
      next: p => {
        this.expedientes = p.contenido;
        this.total = p.totalElementos;
        this.cargando = false;
        this.cdr.markForCheck();
      },
      error
    });
  }
}
