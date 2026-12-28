package com.example.backend.seguimiento.model;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Un renglón de la línea de tiempo del expediente.
 *
 * @param fecha         cuándo ocurrió (la captura la persona)
 * @param area          quién lo movió: Farmacia o Recursos Materiales
 * @param nombre        nombre de quien lo registró (null en eventos anteriores al 11/12/2026)
 * @param oficina       su oficina o departamento
 * @param confirmado    marcó la casilla «confirmo que la información es correcta»
 * @param comentario    observaciones
 * @param registradoPor nombre completo del usuario de SICOMED que lo registró
 * @param registradoEn  fecha y hora del servidor en que se registró
 */
public record EventoSancion(
        long id,
        EtapaSancion etapa,
        LocalDate fecha,
        String detalle,
        String comentario,
        boolean correccion,
        AreaSancion area,
        String nombre,
        String oficina,
        boolean confirmado,
        String registradoPor,
        LocalDateTime registradoEn
) {}
