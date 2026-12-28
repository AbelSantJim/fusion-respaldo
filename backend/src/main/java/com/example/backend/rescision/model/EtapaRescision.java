package com.example.backend.rescision.model;

import java.util.List;

import com.example.backend.sanciones.excepcion.SolicitudInvalidaException;

/**
 * Pasos de la rescisión de un contrato (diagrama de Farmacia del 17/12/2026). Cada paso lo registra una sola área. El
 * flujo depende de si el contrato está formalizado (firmado): ver {@link #flujo(boolean)}.
 *
 * documento: el paso pide el número del documento (oficio, acta o solicitud). destinatario: pide a quién se envió.
 */
public enum EtapaRescision {

    INICIADA("Rescisión iniciada", "Farmacia inició la rescisión del contrato", AreaRescision.FARMACIA, false, false),
    OFICIO_FARMACIA("Oficio de Farmacia", "Farmacia elaboró su oficio", AreaRescision.FARMACIA, true, false),
    ACTA_FARMACIA("Acta de Farmacia", "Farmacia elaboró el acta", AreaRescision.FARMACIA, true, false),
    ENVIADO_RM("Enviado a RM", "Farmacia hizo llegar el oficio y el acta a Recursos Materiales",
            AreaRescision.FARMACIA, false, true),
    RECIBIDO_RM("Recibido por RM", "Recursos Materiales confirmó que recibió el oficio y el acta",
            AreaRescision.RECURSOS_MATERIALES, false, false),
    // No formalizado
    ENVIADO_CONTRALORIA("Enviado a Contraloría", "Recursos Materiales hizo llegar la evidencia a Contraloría",
            AreaRescision.RECURSOS_MATERIALES, false, true),
    // Formalizado
    SOLICITUD_RESCISION("Solicitud de rescisión", "Recursos Materiales elaboró la solicitud de rescisión",
            AreaRescision.RECURSOS_MATERIALES, true, false),
    ACTA_RM("Acta de RM", "Recursos Materiales elaboró su acta", AreaRescision.RECURSOS_MATERIALES, true, false),
    EVIDENCIA_CORREOS("Correos de evidencia", "Se recolectaron los correos de evidencia de la solicitud de rescisión",
            AreaRescision.RECURSOS_MATERIALES, false, false),
    ENVIADO_JURIDICO("Enviado a Jurídico", "Recursos Materiales hizo llegar la información a Jurídico",
            AreaRescision.RECURSOS_MATERIALES, false, true),
    RECIBIDO_JURIDICO("Recibido por Jurídico", "Jurídico confirmó que recibió la información",
            AreaRescision.JURIDICO, false, false),
    ENVIADO_JURIDICO_IMSS("Enviado a Jurídico IMSS-Bienestar",
            "Jurídico envió la documentación a Jurídico IMSS-Bienestar", AreaRescision.JURIDICO, false, true),
    // Fuera del flujo
    CANCELADA("Rescisión cancelada", "Farmacia canceló la rescisión", AreaRescision.FARMACIA, false, false);

    private static final List<EtapaRescision> NO_FORMALIZADO = List.of(INICIADA, OFICIO_FARMACIA, ACTA_FARMACIA,
            ENVIADO_RM, RECIBIDO_RM, ENVIADO_CONTRALORIA);
    private static final List<EtapaRescision> FORMALIZADO = List.of(INICIADA, OFICIO_FARMACIA, ACTA_FARMACIA,
            ENVIADO_RM, RECIBIDO_RM, SOLICITUD_RESCISION, ACTA_RM, EVIDENCIA_CORREOS, ENVIADO_JURIDICO,
            RECIBIDO_JURIDICO, ENVIADO_JURIDICO_IMSS);

    private final String etiqueta;
    private final String descripcion;
    private final AreaRescision area;
    private final boolean documento;
    private final boolean destinatario;

    EtapaRescision(String etiqueta, String descripcion, AreaRescision area, boolean documento, boolean destinatario) {
        this.etiqueta = etiqueta;
        this.descripcion = descripcion;
        this.area = area;
        this.documento = documento;
        this.destinatario = destinatario;
    }

    public String etiqueta() {
        return etiqueta;
    }

    public String descripcion() {
        return descripcion;
    }

    public AreaRescision area() {
        return area;
    }

    public boolean pideDocumento() {
        return documento;
    }

    public boolean pideDestinatario() {
        return destinatario;
    }

    /** Los pasos del trámite, en orden: el último lo concluye (el contrato queda rescindido). */
    public static List<EtapaRescision> flujo(boolean formalizado) {
        return formalizado ? FORMALIZADO : NO_FORMALIZADO;
    }

    public static EtapaRescision desdeParametro(String valor) {
        for (EtapaRescision e : values()) {
            if (e.name().equalsIgnoreCase(valor == null ? "" : valor.trim())) {
                return e;
            }
        }
        throw new SolicitudInvalidaException("Paso de rescisión desconocido: " + valor);
    }
}
