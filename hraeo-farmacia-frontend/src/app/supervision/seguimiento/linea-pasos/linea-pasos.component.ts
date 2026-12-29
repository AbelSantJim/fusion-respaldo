import { Component, Input, OnChanges } from '@angular/core';
import { CommonModule } from '@angular/common';
import { AREAS, EventoSancion, Expediente, FORMAS_PAGO, etapaInfo, montoCalculado } from '../seguimiento.models';
import { dinero, fechaTexto } from '../seguimiento-utilidades';

/** Un paso de la línea de tiempo. */
interface Paso {
  numero: number;
  titulo: string;
  hecho: boolean;
  actual: boolean;
  /** Cuándo ocurrió. */
  fecha: string | null;
  lineas: string[];
  /** Último registro de ese paso: quién y cuándo lo movió. */
  registro: EventoSancion | null;
  tono?: 'ok' | 'mal';
}

/**
 * Los 6 pasos de la sanción, como la guía de un paquete: qué se registró en cada uno, cuándo ocurrió, y quién lo
 * movió (Farmacia, Recursos Materiales o Recursos Financieros; nombre y oficina) con la fecha y hora del registro. Con historial = true
 * muestra además todos los eventos, con las correcciones.
 */
@Component({
  selector: 'app-linea-pasos',
  standalone: true,
  imports: [CommonModule],
  templateUrl: './linea-pasos.component.html',
  styleUrl: './linea-pasos.component.scss'
})
export class LineaPasosComponent implements OnChanges {
  @Input({ required: true }) expediente!: Expediente;
  @Input() historial = false;

  readonly fechaTexto = fechaTexto;
  readonly etapaInfo = etapaInfo;
  readonly areas = AREAS;
  pasos: Paso[] = [];

  ngOnChanges(): void {
    this.pasos = this.armar(this.expediente);
  }

  get eventos(): EventoSancion[] {
    return [...this.expediente.eventos].reverse();
  }

  private armar(e: Expediente): Paso[] {
    const actual = etapaInfo(e.etapa).paso;
    const ultimo = (paso: number) =>
      [...e.eventos].reverse().find(ev => etapaInfo(ev.etapa).paso === paso) ?? null;
    const paso = (numero: number, titulo: string, fecha: string | null, lineas: string[]): Paso => ({
      numero, titulo, fecha, hecho: actual >= numero, actual: actual === numero,
      lineas: actual >= numero ? lineas : [], registro: actual >= numero ? ultimo(numero) : null
    });
    const envio = e.medioReporte === 'CORREO' ? `Por correo a ${e.correoReporte}` : e.medioReporte === 'FISICO' ? 'Entregado en físico' : null;
    const pasos = [
      paso(1, 'Farmacia emite el oficio', e.fechaOficioFarmacia,
        [`Oficio ${e.oficioFarmacia}`, `Cálculo de Farmacia: ${dinero(montoCalculado(e))}`]),
      paso(2, 'Farmacia lo envía a Recursos Materiales', e.fechaReporte,
        [e.reportadoA ? `Para: ${e.reportadoA}` : '', envio ?? ''].filter(Boolean)),
      paso(3, 'Recursos Materiales lo recibe', e.fechaRecepcionRm, ['Confirmó que la información es correcta']),
      paso(4, 'Recursos Materiales elabora su oficio', e.fechaOficioRm,
        [`Oficio ${e.oficioRm ?? '—'}`, `Monto final: ${dinero(e.montoFinal)}`]),
      paso(5, 'Recursos Materiales lo hace llegar al proveedor', e.fechaNotificacion,
        [e.datosDepositoEnviados ? 'Con los datos para el depósito' : 'Sin confirmar el envío de los datos de depósito']),
      paso(6, 'Recursos Financieros confirma el pago', e.fechaResolucion, [])
    ];
    if (e.etapa === 'PAGADA') {
      pasos[5] = { ...pasos[5], titulo: 'El proveedor pagó', tono: 'ok', lineas: [
        `${dinero(e.montoPagado)} · ${e.formaPago ? FORMAS_PAGO[e.formaPago] : ''}`,
        e.formaPago === 'DEPOSITO' ? `Cuenta ${e.cuentaDeposito} · ${e.bancoReceptor}` : `Factura ${e.facturaDescuento}`,
        `Referencia ${e.referenciaPago ?? '—'}`] };
    } else if (e.etapa === 'NO_PAGADA') {
      pasos[5] = { ...pasos[5], titulo: 'Obligación pendiente: el proveedor no ha pagado', tono: 'mal',
                    lineas: [`Motivo: ${e.motivoNoPago}`, 'Se cierra cuando Recursos Financieros registre el pago'] };
    }
    return pasos;
  }
}
