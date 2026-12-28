package com.example.backend.rescision.model;

import java.time.LocalDate;

/**
 * Registro de un paso. Si es el paso en que va la rescisión, es una corrección.
 *
 * @param documento    número del oficio, acta o solicitud (los pasos que lo piden)
 * @param destinatario a quién se envió (los pasos de envío)
 * @param confirmado   casilla «confirmo que la información es correcta» (obligatoria para RM y Jurídico)
 */
public record AvanceRescision(
        String etapa,
        LocalDate fecha,
        String nombre,
        String oficina,
        Boolean confirmado,
        String documento,
        String destinatario,
        String comentario
) {}
