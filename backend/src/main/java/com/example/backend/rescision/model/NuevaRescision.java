package com.example.backend.rescision.model;

import java.time.LocalDate;

/**
 * Inicio de una rescisión (botón «Rescindir contrato»).
 *
 * @param contratoClave el contrato elegido: empresa|proveedor|número
 * @param formalizado si el contrato ya fue firmado (lo indica el personal: el ERP no lo sabe)
 * @param fecha       cuándo se decidió (hoy si viene vacía)
 * @param nombre      quien la inicia (obligatorio)
 * @param oficina     su oficina (opcional; "Farmacia" si viene vacía)
 * @param motivo      por qué (opcional)
 */
public record NuevaRescision(
        String contratoClave,
        Boolean formalizado,
        LocalDate fecha,
        String nombre,
        String oficina,
        String motivo
) {}
