package com.example.backend.rescision.model;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Un renglón de la línea de tiempo de la rescisión. */
public record EventoRescision(
        long id,
        EtapaRescision etapa,
        String etapaEtiqueta,
        LocalDate fecha,
        String detalle,
        String documento,
        String destinatario,
        String comentario,
        boolean correccion,
        AreaRescision area,
        String nombre,
        String oficina,
        boolean confirmado,
        String registradoPor,   // nombre completo del usuario de SICOMED
        LocalDateTime registradoEn
) {}
