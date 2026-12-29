import { ChangeDetectorRef, Component, OnDestroy, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { Subscription } from 'rxjs';
import { RecursosFinancierosService, RecursosMaterialesService } from '../../seguimiento/recursos-materiales.service';
import { AREAS, AvanceSancion, EventoSancion, Expediente, TIPOS_OFICIO, etapaInfo, montoCalculado } from '../../seguimiento/seguimiento.models';
import { dinero, fechaTexto, mensajeError } from '../../seguimiento/seguimiento-utilidades';
import { DesgloseClavesComponent } from '../../seguimiento/desglose-claves/desglose-claves.component';
import { LineaPasosComponent } from '../../seguimiento/linea-pasos/linea-pasos.component';
import { FormularioPasoComponent } from '../../seguimiento/formulario-paso/formulario-paso.component';
import { BANDEJAS, TOCA_A_RM, areaDeRuta, pasoPorConfirmar } from '../bandeja/bandeja-rm.component';

/**
 * Expediente de una sanción para Recursos Materiales o Recursos Financieros (data.area de la ruta): los datos del
 * oficio de Farmacia, el cálculo por clave, el
 * formulario del paso que le toca (con su casilla de confirmación, nombre y oficina) y la línea de tiempo con quién
 * movió cada paso y cuándo. No tiene ligas al resto de la plataforma.
 */
@Component({
  selector: 'app-expediente-rm',
  standalone: true,
  imports: [CommonModule, RouterLink, DesgloseClavesComponent, LineaPasosComponent, FormularioPasoComponent],
  templateUrl: './expediente-rm.component.html',
  styleUrl: '../recursos-materiales.scss'
})
export class ExpedienteRmComponent implements OnInit, OnDestroy {
  private readonly ruta = inject(ActivatedRoute);
  readonly area = areaDeRuta(this.ruta);
  readonly bandeja = BANDEJAS[this.area];
  readonly nombreArea = AREAS[this.area];
  private readonly servicio: RecursosMaterialesService = this.area === 'RECURSOS_FINANCIEROS'
    ? inject(RecursosFinancierosService) : inject(RecursosMaterialesService);
  private readonly cdr = inject(ChangeDetectorRef);
  private subs = new Subscription();

  readonly dinero = dinero;
  readonly montoCalculado = montoCalculado;
  readonly fechaTexto = fechaTexto;
  readonly etapaInfo = etapaInfo;
  readonly pasoPorConfirmar = pasoPorConfirmar;
  readonly tiposOficio = TIPOS_OFICIO;
  readonly toca = TOCA_A_RM;

  id = 0;
  expediente: Expediente | null = null;
  cargando = true;
  error: string | null = null;
  /** El paso que se acaba de registrar, para el aviso de confirmación. */
  registrado: EventoSancion | null = null;
  /** En expedientes concluidos el formulario solo se abre para corregir. */
  corrigiendo = false;

  readonly enviar = (avance: AvanceSancion) => this.servicio.avanzar(this.id, avance);

  ngOnInit(): void {
    this.subs.add(this.ruta.paramMap.subscribe(params => {
      this.id = Number(params.get('id'));
      this.cargar();
    }));
  }

  ngOnDestroy(): void {
    this.subs.unsubscribe();
  }

  /** Ya no le toca nada a esta área: cerrado o, para RM, ya notificado al proveedor. */
  get concluido(): boolean {
    return !!this.expediente && !this.bandeja.enProceso.includes(this.expediente.etapa);
  }

  guardado(e: Expediente): void {
    this.expediente = e;
    this.registrado = e.eventos[e.eventos.length - 1] ?? null;
    this.corrigiendo = false;
    this.cdr.markForCheck();
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  private cargar(): void {
    this.cargando = true;
    this.error = null;
    this.registrado = null;
    this.subs.add(this.servicio.getExpediente(this.id).subscribe({
      next: e => {
        this.expediente = e;
        this.cargando = false;
        this.cdr.markForCheck();
      },
      error: (e: HttpErrorResponse) => {
        this.error = mensajeError(e, 'No se pudo abrir la sanción.');
        this.cargando = false;
        this.cdr.markForCheck();
      }
    }));
  }
}
