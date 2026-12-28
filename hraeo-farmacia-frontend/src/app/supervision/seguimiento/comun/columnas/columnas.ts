/** Un dato que sale como columna en Excel / PDF. */
export interface CampoArchivo<T> {
  /** Encabezado en el archivo. */
  etiqueta: string;
  /** Valor para Excel (los números se quedan como número). */
  valor: (fila: T) => string | number | null | undefined;
  /** Texto para el PDF; si falta, el valor tal cual. */
  texto?: (fila: T) => string;
}

/**
 * Una casilla del botón "Columnas": una columna de la tabla, con los datos que lleva al archivo (una columna de la
 * tabla puede juntar varios, p. ej. "Proveedor" = nombre y clave).
 */
export interface ColumnaTabla<T> {
  /** Identificador estable (se guarda en el navegador); no cambiarlo sin motivo. */
  clave: string;
  /** Nombre en el selector (el de la columna de la tabla). */
  etiqueta: string;
  /** Lo que sale en Excel / PDF; si falta, un solo campo con la etiqueta de la columna y valor / texto. */
  campos?: CampoArchivo<T>[];
  valor?: (fila: T) => string | number | null | undefined;
  texto?: (fila: T) => string;
  /** No hay columna en la tabla: solo sale en el archivo. */
  soloArchivo?: boolean;
  /** Si viene marcada la primera vez (por defecto, sí). */
  marcada?: boolean;
}

/**
 * Qué columnas se ven en la tabla y salen en Excel / PDF (el botón "Columnas"). La elección se recuerda en este
 * navegador (localStorage, por pantalla); las columnas nuevas entran con su valor por defecto y las que ya no existen
 * se ignoran.
 */
export class SeleccionColumnas<T> {
  private elegidas: Set<string>;

  constructor(private readonly almacen: string, readonly columnas: ColumnaTabla<T>[]) {
    this.elegidas = new Set(columnas.filter(c => c.marcada !== false).map(c => c.clave));
    try {
      const guardado = localStorage.getItem(this.llave);
      if (guardado) {
        const { marcadas, conocidas } = JSON.parse(guardado) as { marcadas: string[]; conocidas: string[] };
        const nuevas = columnas.filter(c => !conocidas.includes(c.clave) && c.marcada !== false).map(c => c.clave);
        this.elegidas = new Set([...marcadas.filter(k => columnas.some(c => c.clave === k)), ...nuevas]);
      }
    } catch {
      // Sin localStorage o con datos viejos: se queda la elección por defecto
    }
  }

  private get llave(): string {
    return 'columnas.' + this.almacen;
  }

  /** La columna se ve en la tabla y sale en el archivo. */
  incluida(clave: string): boolean {
    return this.elegidas.has(clave);
  }

  /** Reemplaza la elección (al pulsar Aceptar en el selector) y la recuerda. */
  guardar(claves: Iterable<string>): void {
    this.elegidas = new Set(claves);
    try {
      localStorage.setItem(this.llave, JSON.stringify({
        marcadas: [...this.elegidas], conocidas: this.columnas.map(c => c.clave)
      }));
    } catch {
      // Sin localStorage: vale solo mientras siga abierta la pantalla
    }
  }

  /** Las columnas elegidas, en el orden de la tabla. */
  get elegidasEnOrden(): ColumnaTabla<T>[] {
    return this.columnas.filter(c => this.elegidas.has(c.clave));
  }

  /** Los campos del archivo, en orden. */
  private get campos(): CampoArchivo<T>[] {
    return this.elegidasEnOrden.flatMap(c => c.campos ?? [{ etiqueta: c.etiqueta, valor: c.valor ?? (() => null), texto: c.texto }]);
  }

  /** Filas para ExportacionService.exportToExcel: un objeto por fila con las columnas elegidas. */
  excel(filas: T[]): Record<string, string | number | null>[] {
    const campos = this.campos;
    return filas.map(f => Object.fromEntries(campos.map(c => [c.etiqueta, c.valor(f) ?? null])));
  }

  /** Encabezados y filas para ExportacionService.exportToPdf. */
  pdf(filas: T[]): { encabezados: string[]; filas: string[][] } {
    const campos = this.campos;
    return {
      encabezados: campos.map(c => c.etiqueta),
      filas: filas.map(f => campos.map(c => c.texto ? c.texto(f) : String(c.valor(f) ?? '')))
    };
  }
}
