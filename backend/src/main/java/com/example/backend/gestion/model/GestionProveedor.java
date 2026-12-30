package com.example.backend.gestion.model;

import java.time.LocalDateTime;

/** Proveedores capturados en la plataforma (origen SISTEMA, tabla proveedor_sistema, V103). */
public final class GestionProveedor {

    private GestionProveedor() {}

    /** Datos que se capturan. Solo el nombre es obligatorio. */
    public record DatosProveedor(String nombre, String rfc, String contacto, String correo, String telefono,
            String domicilio, String notas) {}

    /** Proveedor propio vigente. clave = SIS-00001 (con ella se liga a contratos y pedidos). */
    public record ProveedorPropio(int id, String clave, String nombre, String rfc, String contacto, String correo,
            String telefono, String domicilio, String notas, int contratos, LocalDateTime creadoEn, String creadoPor,
            LocalDateTime modificadoEn, String modificadoPor) {}
}
