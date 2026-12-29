package com.example.backend.rescision.model;

import com.example.backend.sanciones.excepcion.SolicitudInvalidaException;

/**
 * Documentos en Word que Farmacia genera durante la rescisión (formatos del 29/12/2026), uno por rescisión y cada uno
 * ligado a su paso. Salen sin membrete: Farmacia pega el del año en Word.
 */
public enum TipoDocumentoRescision {

    /** Oficio a Recursos Materiales que solicita la rescisión, con las órdenes sin recepción. */
    SOLICITUD("Solicitud de rescisión", EtapaRescision.OFICIO_FARMACIA),
    /** Acta circunstanciada de hechos: el almacén no recibió los medicamentos. */
    ACTA("Acta circunstanciada de hechos", EtapaRescision.ACTA_FARMACIA),
    /** Oficio con que Farmacia entrega la solicitud y el acta a Recursos Materiales (RM lo sella como acuse). */
    ENTREGA("Oficio de entrega a Recursos Materiales", EtapaRescision.ENVIADO_RM);

    private final String etiqueta;
    private final EtapaRescision etapa;

    TipoDocumentoRescision(String etiqueta, EtapaRescision etapa) {
        this.etiqueta = etiqueta;
        this.etapa = etapa;
    }

    public String etiqueta() {
        return etiqueta;
    }

    /** El paso de la rescisión en que se usa. */
    public EtapaRescision etapa() {
        return etapa;
    }

    public static TipoDocumentoRescision desdeParametro(String valor) {
        try {
            return valueOf(valor == null ? "" : valor.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new SolicitudInvalidaException("El documento debe ser SOLICITUD, ACTA o ENTREGA.");
        }
    }
}
