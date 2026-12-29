import { ChangeDetectorRef, Component, EventEmitter, Input, OnChanges, OnDestroy, Output, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { Subscription } from 'rxjs';
import { CampoFechaComponent } from '../../seguimiento/comun/campo-fecha/campo-fecha.component';
import { errorDeBlob } from '../../seguimiento/oficio-word/oficio-word.component';
import { dinero, fechaTexto, mensajeError } from '../../seguimiento/seguimiento-utilidades';
import { RescisionService } from '../rescision.service';
import { DOCUMENTOS_RESCISION, DocumentoRescision, TipoDocumentoRescision } from '../rescision.models';

/**
 * Documento en Word de la rescisión, con los formatos de Farmacia: la solicitud de rescisión a Recursos Materiales,
 * el acta circunstanciada de hechos o el oficio de entrega a Recursos Materiales. La plataforma propone los datos (del
 * contrato, de las órdenes sin recepción y de los parámetros); Farmacia los ajusta y descarga el Word, sin membrete,
 * para pegar el del año y terminarlo en Word.
 */
@Component({
  selector: 'app-documento-rescision',
  standalone: true,
  imports: [CommonModule, FormsModule, CampoFechaComponent],
  templateUrl: './documento-rescision.component.html',
  styleUrl: './documento-rescision.component.scss'
})
export class DocumentoRescisionComponent implements OnChanges, OnDestroy {
  @Input({ required: true }) rescisionId!: number;
  @Input({ required: true }) tipo!: TipoDocumentoRescision;
  @Input() folio: string | null = null;
  @Output() cerrar = new EventEmitter<void>();

  private readonly servicio = inject(RescisionService);
  private readonly cdr = inject(ChangeDetectorRef);
  private subs = new Subscription();

  readonly documentos = DOCUMENTOS_RESCISION;
  readonly dinero = dinero;
  readonly fechaTexto = fechaTexto;

  form: DocumentoRescision | null = null;
  cargando = true;
  descargando = false;
  error: string | null = null;
  /** Nombre del archivo recién descargado: mientras no sea null se muestra la alerta de revisión. */
  descargado: string | null = null;

  ngOnChanges(): void {
    this.cargando = true;
    this.error = null;
    this.descargado = null;
    this.subs.add(this.servicio.getDocumento(this.rescisionId, this.tipo).subscribe({
      next: d => {
        this.form = { ...d, firmas: d.firmas.map(f => ({ ...f })) };
        this.cargando = false;
        this.cdr.markForCheck();
      },
      error: (e: HttpErrorResponse) => {
        this.error = mensajeError(e, 'No se pudieron obtener los datos del documento.');
        this.cargando = false;
        this.cdr.markForCheck();
      }
    }));
  }

  ngOnDestroy(): void {
    this.subs.unsubscribe();
  }

  get esOficio(): boolean {
    return this.tipo !== 'ACTA';
  }

  /** El número sugerido trae ___ en lugar del consecutivo. */
  get faltaConsecutivo(): boolean {
    return !!this.form?.numero?.includes('_');
  }

  get total(): number {
    return (this.form?.renglones ?? []).reduce((s, r) => s + (r.importe ?? 0), 0);
  }

  /** Etiqueta de cada firma según su lugar en el documento. */
  lugarFirma(i: number): string {
    if (this.tipo === 'ACTA') {
      return i === 0 ? 'Preside (al centro, abajo)' : i === 1 ? 'Firma a la izquierda' : 'Firma a la derecha';
    }
    if (this.tipo === 'SOLICITUD') {
      return ['Arriba a la izquierda', 'Arriba a la derecha', 'Abajo a la izquierda', 'Abajo a la derecha'][i] ?? `Firma ${i + 1}`;
    }
    return 'Firma';
  }

  descargar(): void {
    if (!this.form) return;
    this.descargando = true;
    this.error = null;
    this.descargado = null;
    const archivo = `${this.documentos[this.tipo].archivo} ${this.folio ?? this.rescisionId}.docx`;
    this.subs.add(this.servicio.descargarDocumento(this.rescisionId, this.form).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        const enlace = document.createElement('a');
        enlace.href = url;
        enlace.download = archivo;
        enlace.click();
        setTimeout(() => URL.revokeObjectURL(url), 1000);
        this.descargando = false;
        this.descargado = archivo;
        this.cdr.markForCheck();
        setTimeout(() => document.getElementById('documento-revisar-ok')?.focus());
      },
      error: async (e: HttpErrorResponse) => {
        this.error = await errorDeBlob(e, 'No se pudo generar el documento.');
        this.descargando = false;
        this.cdr.markForCheck();
      }
    }));
  }
}
