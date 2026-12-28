import { ChangeDetectorRef, Component, OnDestroy, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { Subscription } from 'rxjs';
import { RescisionService } from '../rescision.service';
import { AREAS_RESCISION, AreaRescision, ESTATUS_RESCISION, RescisionResumen } from '../rescision.models';
import { PaginacionComponent } from '../../seguimiento/comun/paginacion/paginacion.component';
import { fechaTexto, mensajeError, registroTexto } from '../../seguimiento/seguimiento-utilidades';
import { DetalleRescisionComponent } from '../detalle-rescision/detalle-rescision.component';

/**
 * Bandeja de rescisiones de Recursos Materiales (/recursos-materiales/rescisiones) y de Jurídico (/juridico). El área
 * viene en data.area de la ruta. Son pantallas sin menú lateral: cada área solo ve las rescisiones que ya le llegaron y
 * solo registra sus pasos (en el modal de la rescisión). «En proceso» separa lo que le toca de lo que espera a otra área.
 */
@Component({
  selector: 'app-bandeja-rescisiones',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, PaginacionComponent, DetalleRescisionComponent],
  templateUrl: './bandeja-rescisiones.component.html',
  styleUrl: './bandeja-rescisiones.component.scss'
})
export class BandejaRescisionesComponent implements OnInit, OnDestroy {
  private readonly servicio = inject(RescisionService);
  private readonly ruta = inject(ActivatedRoute);
  private readonly cdr = inject(ChangeDetectorRef);
  private sub?: Subscription;

  readonly fechaTexto = fechaTexto;
  readonly registroTexto = registroTexto;
  readonly estatus = ESTATUS_RESCISION;
  readonly areas = AREAS_RESCISION;

  area: AreaRescision = 'RECURSOS_MATERIALES';
  concluidas = false;
  busqueda = '';
  pagina = 1;
  porPagina = 25;
  total = 0;
  rescisiones: RescisionResumen[] = [];
  cargando = false;
  error: string | null = null;
  abierta: number | null = null;

  ngOnInit(): void {
    this.area = (this.ruta.snapshot.data['area'] as AreaRescision) ?? 'RECURSOS_MATERIALES';
    this.cargar();
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
  }

  get esRm(): boolean {
    return this.area === 'RECURSOS_MATERIALES';
  }

  get meTocan(): RescisionResumen[] {
    return this.rescisiones.filter(r => r.siguienteArea === this.area);
  }

  get enEspera(): RescisionResumen[] {
    return this.rescisiones.filter(r => r.siguienteArea !== this.area);
  }

  /** Para las filas de la plantilla (let-r no tiene tipo). */
  info(r: RescisionResumen): { etiqueta: string; badge: string } {
    return this.estatus[r.estatus];
  }

  areaTexto(r: RescisionResumen): string {
    return r.siguienteArea ? this.areas[r.siguienteArea] : '';
  }

  elegir(concluidas: boolean): void {
    this.concluidas = concluidas;
    this.pagina = 1;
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

  cargar(): void {
    this.sub?.unsubscribe();
    this.cargando = true;
    this.error = null;
    this.sub = this.servicio.getRescisionesDe(this.area, this.concluidas, this.busqueda, this.pagina - 1, this.porPagina)
      .subscribe({
        next: p => {
          this.rescisiones = p.contenido;
          this.total = p.totalElementos;
          this.cargando = false;
          this.cdr.markForCheck();
        },
        error: (e: HttpErrorResponse) => {
          this.error = mensajeError(e, 'No se pudieron consultar las rescisiones.');
          this.cargando = false;
          this.cdr.markForCheck();
        }
      });
  }
}
