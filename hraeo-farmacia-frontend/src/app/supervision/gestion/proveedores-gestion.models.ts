/** ERP = copiado de Intelisis (solo lectura); SISTEMA = capturado en la plataforma. */
export type OrigenRegistro = 'ERP' | 'SISTEMA';

/** Coinciden con los records de GestionProveedor.java. */
export interface DatosProveedor {
  nombre: string; rfc: string | null; contacto: string | null; correo: string | null; telefono: string | null;
  domicilio: string | null; notas: string | null;
}

/** Proveedor propio vigente. clave = SIS-00001 (con ella se liga a contratos y pedidos). */
export interface ProveedorPropio extends DatosProveedor {
  id: number; clave: string; contratos: number; creadoEn: string; creadoPor: string;
  modificadoEn: string | null; modificadoPor: string | null;
}
