package com.example.backend.gestion.service;

import com.example.backend.sanciones.excepcion.SolicitudInvalidaException;

/** Limpieza y validación de los textos capturados (mismos mensajes que SIGEPA). */
final class Textos {

    private Textos() {}

    static String texto(String valor, String campo, int max, boolean obligatorio) {
        String t = valor == null ? "" : valor.trim();
        if (t.isEmpty()) {
            if (obligatorio) throw new SolicitudInvalidaException("'" + campo + "' es obligatorio");
            return null;
        }
        if (t.length() > max) {
            throw new SolicitudInvalidaException("'" + campo + "' no puede superar los " + max + " caracteres");
        }
        return t;
    }

    static String busqueda(String valor) {
        String b = valor == null || valor.isBlank() ? null : valor.trim();
        if (b != null && b.length() > 200) {
            throw new SolicitudInvalidaException("El término de búsqueda no puede superar los 200 caracteres");
        }
        return b;
    }
}
