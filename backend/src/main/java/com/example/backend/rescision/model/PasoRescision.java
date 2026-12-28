package com.example.backend.rescision.model;

import java.time.LocalDate;

/**
 * Un paso del flujo de la rescisión, para dibujar en qué punto va. estado: HECHO, ACTUAL (el que sigue) o PENDIENTE.
 * fecha: cuándo se hizo (la última vez, si se corrigió).
 */
public record PasoRescision(
        int numero,
        EtapaRescision etapa,
        String etiqueta,
        String descripcion,
        AreaRescision area,
        String areaEtiqueta,
        boolean pideDocumento,
        boolean pideDestinatario,
        String estado,
        LocalDate fecha
) {}
