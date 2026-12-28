package com.example.backend.rescision.model;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Una rescisión en las listas. Las faltas son las de hoy (la búsqueda y las rescisiones muestran lo mismo); las
 * congeladas al iniciar están en el detalle. siguiente: el paso que falta (null si ya concluyó o se canceló).
 */
public record RescisionResumen(
        long id,
        String folio,
        String contratoClave,
        String contrato,
        String proveedor,
        boolean formalizado,
        EstatusRescision estatus,
        EtapaRescision etapa,
        String etapaEtiqueta,
        EtapaRescision siguiente,
        String siguienteEtiqueta,
        AreaRescision siguienteArea,
        int pasoActual,
        int totalPasos,
        LocalDate fechaInicio,
        LocalDateTime ultimoRegistro,
        int ordenesTarde,
        int ordenesSinRecepcion,
        int faltas,
        int sanciones,
        int sancionesPagadas
) {}
