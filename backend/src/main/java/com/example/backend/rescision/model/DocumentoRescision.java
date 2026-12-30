package com.example.backend.rescision.model;

import java.time.LocalDate;
import java.util.List;

/**
 * Datos de un documento de la rescisión. La plataforma los sugiere (parámetros rescision_solicitud.*, rescision_acta.*
 * y rescision_entrega.*, V106, y los datos del contrato) y Farmacia los ajusta antes de descargar el Word. Cada tipo
 * usa solo sus campos; los demás llegan vacíos. destinatarioCargo y ccp pueden traer varios renglones.
 *
 * @param numero              número del oficio (solicitud y entrega; el acta no lleva)
 * @param saludo              entrega: «Estimado Lic. …» antes del texto
 * @param descripcionContrato solicitud: «contrato abierto para la adquisición … ejercicio fiscal 2026»
 * @param vigencia            solicitud: «del 02 de enero al 31 de diciembre de 2026»
 * @param correoRm            solicitud: correo de Recursos Materiales desde el que se enviaron las órdenes
 * @param correosProveedor    solicitud: correos del proveedor para notificaciones
 * @param horaInicio          acta: HH:mm en que se abre (va en palabras: «las catorce horas»)
 * @param horaFin             acta: HH:mm en que se cierra
 * @param oficioSolicitud     entrega: número de la solicitud de rescisión que se entrega
 * @param renglones           solicitud: tabla de las órdenes sin recepción (solo lectura: se recalcula al descargar)
 * @param claves              acta: claves que no se entregaron (solo lectura)
 * @param avisos              lo que Farmacia debe revisar (solo lectura)
 */
public record DocumentoRescision(
        TipoDocumentoRescision tipo,
        String numero,
        LocalDate fecha,
        String lugar,
        String asunto,
        String destinatarioNombre,
        String destinatarioCargo,
        String saludo,
        String contrato,
        String proveedor,
        String procedimiento,
        String descripcionContrato,
        String vigencia,
        String correoRm,
        String correosProveedor,
        String ciudad,
        String instalaciones,
        String domicilio,
        String horaInicio,
        String horaFin,
        String oficioSolicitud,
        List<FirmaDocumento> firmas,
        String ccp,
        List<RenglonSolicitud> renglones,
        List<String> claves,
        List<String> avisos
) {}
