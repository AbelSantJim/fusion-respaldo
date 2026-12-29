import { ChangeDetectorRef, Component, OnDestroy, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { Subscription } from 'rxjs';
import { RecursosFinancierosService, RecursosMaterialesService } from '../../seguimiento/recursos-materiales.service';
import { AREAS, AreaSancion, EtapaSancion, ExpedienteResumen, TIPOS_OFICIO, etapaInfo, montoCalculado } from '../../seguimiento/seguimiento.models';
import { PaginacionComponent } from '../../seguimiento/comun/paginacion/paginacion.component';
import { dinero, fechaTexto, mensajeError, registroTexto } from '../../seguimiento/seguimiento-utilidades';

/** Lo que le toca hacer a Recursos Materiales (pasos 3 a 5) o a Recursos Financieros (paso 6) según el paso actual. */
export const TOCA_A_RM: Partial<Record<EtapaSancion, string>> = {
  ENVIADO_RM: 'Confirmar que recibió el oficio',
  RECIBIDO_RM: 'Registrar su oficio para el proveedor',
  OFICIO_RM: 'Confirmar que lo hizo llegar al proveedor',
  NOTIFICADA: 'Confirmar los datos del pago y si el proveedor pagó',
  NO_PAGADA: 'Obligación pendiente: registrar el pago cuando el proveedor pague'
};

/** Área de la pantalla (Recursos Materiales o Recursos Financieros), de los datos de la ruta. */
export type AreaBandeja = Extract<AreaSancion, 'RECURSOS_MATERIALES' | 'RECURSOS_FINANCIEROS'>;

/** Ruta, servicio y grupos de «En proceso» de cada área (28/12/2026: el pago lo confirma Recursos Financieros). */
export const BANDEJAS: Record<AreaBandeja, { ruta: string; enProceso: EtapaSancion[]; intro: string }> = {
  RECURSOS_MATERIALES: {
    ruta: '/supervision/recursos-materiales',
    enProceso: ['ENVIADO_RM', 'RECIBIDO_RM', 'OFICIO_RM'],
    intro: 'Aquí están las sanciones que Farmacia le envió a Recursos Materiales, agrupadas por lo que falta hacer. '
      + 'Ya notificadas al proveedor, el pago lo confirma Recursos Financieros.'
  },
  RECURSOS_FINANCIEROS: {
    ruta: '/supervision/recursos-financieros',
    enProceso: ['NOTIFICADA', 'NO_PAGADA'],
    intro: 'Aquí están las sanciones que Recursos Materiales ya hizo llegar al proveedor. Confirma los datos del pago '
      + '(depósito o descuento en factura) y si el proveedor pagó. Si no ha pagado queda como obligación pendiente '
      + 'y sigue aquí hasta que registres el pago.'
  }
};

/** El paso que falta confirmar (1–6): el siguiente al actual; en la obligación pendiente sigue siendo el 6. */
export function pasoPorConfirmar(etapa: EtapaSancion): number {
  return Math.min(etapaInfo(etapa).paso + 1, 6);
}

export function areaDeRuta(ruta: ActivatedRoute): AreaBandeja {
  return ruta.snapshot.data['area'] === 'RECURSOS_FINANCIEROS' ? 'RECURSOS_FINANCIEROS' : 'RECURSOS_MATERIALES';
}

interface Grupo {
  etapa: EtapaSancion;
  titulo: string;
  expedientes: ExpedienteResumen[];
}

/**
 * Bandeja de Recursos Materiales (o de Recursos Financieros, con data.area en la ruta): las sanciones que le toca
 * confirmar a esa área. Es una pantalla aparte, sin menú: desde aquí solo se abre el expediente de cada sanción.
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
  private readonly ruta = inject(ActivatedRoute);
  readonly area = areaDeRuta(this.ruta);
  readonly bandeja = BANDEJAS[this.area];
  readonly nombreArea = AREAS[this.area];
  private readonly servicio: RecursosMaterialesService = this.area === 'RECURSOS_FINANCIEROS'
    ? inject(RecursosFinancierosService) : inject(RecursosMaterialesService);
  private readonly cdr = inject(ChangeDetectorRef);
  private sub?: Subscription;

  readonly dinero = dinero;
  readonly montoCalculado = montoCalculado;
  readonly fechaTexto = fechaTexto;
  readonly registroTexto = registroTexto;
  readonly etapaInfo = etapaInfo;
  readonly pasoPorConfirmar = pasoPorConfirmar;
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

  /** La orden de suministro del oficio: deductiva = las canceladas; pena sin orden = todo el pedido. */
  orden(x: ExpedienteResumen): string {
    return x.tipo === 'DEDUCTIVA' ? 'Las órdenes canceladas' : x.ordenSuministro || 'Todo el pedido';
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
          this.grupos = this.bandeja.enProceso.map(etapa => ({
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
