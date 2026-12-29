import { Injectable, inject } from '@angular/core';
import { jsPDF } from 'jspdf';
import autoTable from 'jspdf-autotable';
import * as XLSX from 'xlsx';
import { Session } from '../../auth/session';

// Exportación del Seguimiento de sanciones. Misma API que ExportacionService de SIGEPA (los componentes se copiaron
// tal cual), sobre las librerías que ya trae SICOMED (xlsx y jspdf). SIGEPA mostraba primero una vista previa; aquí
// «previsualizar» descarga directamente. Como los reportes de SICOMED, cada archivo dice quién lo generó y cuándo.

export interface FiltroExportacion {
  etiqueta: string;
  valor: string;
}

export interface OpcionesExportacion {
  titulo?: string;
  descripcion?: string;
  filtros?: FiltroExportacion[];
  nota?: string;
  registrosTotales?: number;
}

@Injectable({ providedIn: 'root' })
export class ExportacionService {
  private readonly session = inject(Session);

  previsualizarExcel(data: Record<string, unknown>[], fileName: string, opciones: OpcionesExportacion = {}): void {
    this.exportToExcel(data, fileName, opciones);
  }

  previsualizarPdf(title: string, headers: string[], rows: unknown[][], opciones: OpcionesExportacion = {}): void {
    this.exportToPdf(title, headers, rows, opciones);
  }

  exportToExcel(data: Record<string, unknown>[], fileName: string, opciones: OpcionesExportacion = {}): void {
    const encabezados = Object.keys(data[0] ?? {});
    const arriba: unknown[][] = [[opciones.titulo ?? fileName.replace(/_/g, ' ')], [this.generado()]];
    for (const f of opciones.filtros ?? []) arriba.push([`${f.etiqueta}: ${f.valor}`]);
    if (opciones.nota) arriba.push([opciones.nota]);
    arriba.push([]);
    const hoja = XLSX.utils.aoa_to_sheet([...arriba, encabezados, ...data.map(r => encabezados.map(e => r[e] ?? ''))]);
    hoja['!cols'] = encabezados.map(e => ({ wch: Math.min(60, Math.max(e.length + 2,
      ...data.slice(0, 200).map(r => String(r[e] ?? '').length + 2))) }));
    const libro = XLSX.utils.book_new();
    XLSX.utils.book_append_sheet(libro, hoja, 'Datos');
    XLSX.writeFile(libro, `${limpio(fileName)}.xlsx`);
  }

  exportToPdf(title: string, headers: string[], rows: unknown[][], opciones: OpcionesExportacion = {}): void {
    const doc = new jsPDF({ orientation: 'landscape', unit: 'pt', format: 'letter' });
    doc.setFontSize(13);
    doc.text(opciones.titulo ?? title, 40, 40);
    doc.setFontSize(9);
    const lineas = [this.generado(), ...(opciones.filtros ?? []).map(f => `${f.etiqueta}: ${f.valor}`)];
    if (opciones.nota) lineas.push(opciones.nota);
    lineas.forEach((l, i) => doc.text(l, 40, 58 + i * 12));
    autoTable(doc, {
      startY: 66 + lineas.length * 12,
      head: [headers],
      body: rows.map(r => r.map(c => (c == null ? '' : String(c)))),
      styles: { fontSize: 7.5, cellPadding: 3 },
      headStyles: { fillColor: [97, 18, 50] },
    });
    doc.save(`${limpio(title)}.pdf`);
  }

  /** «Generado el 28/12/26, 10:15 por Nombre Apellido», con el mismo respaldo que el pie de los reportes de SICOMED. */
  private generado(): string {
    const fecha = new Date().toLocaleString('es-MX', { dateStyle: 'short', timeStyle: 'short' });
    return `Generado el ${fecha} por ${this.session.usuarioActual()?.nombreCompleto || 'usuario del sistema'}`;
  }
}

function limpio(nombre: string): string {
  return nombre.replace(/[\\/:*?"<>|]+/g, '').replace(/\s+/g, '_');
}
