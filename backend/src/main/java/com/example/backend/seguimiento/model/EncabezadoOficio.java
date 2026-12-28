package com.example.backend.seguimiento.model;

import java.time.LocalDate;

/**
 * Los datos del oficio que no salen del pedido. La plataforma los sugiere (parámetros oficio.* y, en el de cancelación,
 * oficio_cancelacion.*) y Farmacia los ajusta antes de descargar. destinatarioCargo, firmanteCargo y ccp pueden traer
 * varios renglones separados por salto de línea.
 *
 * @param solicitud lo que se solicita («pena convencional»; en cancelación, p. ej. «PENA CONVENCIONAL Y RESCISIÓN DE
 *                  CONTRATO»); vacío = «pena convencional»
 * @param parrafo   párrafo después de la tabla (en cancelación, la línea de captura); vacío = ninguno
 * @param fechasEntrega fecha de entrega que captura Farmacia para cada renglón de la tabla, en el mismo orden; null (la
 *                  lista o un elemento) = la del ERP. Los días de atraso del renglón se calculan con ella
 */
public record EncabezadoOficio(
        String numero,
        LocalDate fecha,
        String lugar,
        String asunto,
        String destinatarioNombre,
        String destinatarioCargo,
        String firmanteNombre,
        String firmanteCargo,
        String ccp,
        String elaboro,
        String solicitud,
        String parrafo,
        java.util.List<LocalDate> fechasEntrega
) {

    public EncabezadoOficio(String numero, LocalDate fecha, String lugar, String asunto, String destinatarioNombre,
                            String destinatarioCargo, String firmanteNombre, String firmanteCargo, String ccp,
                            String elaboro, String solicitud, String parrafo) {
        this(numero, fecha, lugar, asunto, destinatarioNombre, destinatarioCargo, firmanteNombre, firmanteCargo, ccp,
                elaboro, solicitud, parrafo, null);
    }
}
