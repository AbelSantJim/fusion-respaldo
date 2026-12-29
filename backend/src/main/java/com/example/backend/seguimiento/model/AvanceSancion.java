package com.example.backend.seguimiento.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Registro de un paso. Si es la misma etapa en que va el expediente, es una corrección de sus datos.
 *
 * @param etapa          la etapa que se registra
 * @param fecha          cuándo ocurrió (no puede ser futura)
 * @param nombre         quien lo registra (obligatorio)
 * @param oficina        su oficina o departamento (obligatorio para Recursos Materiales)
 * @param confirmado     casilla «confirmo que la información es correcta» (obligatoria del paso 3 en adelante)
 * @param comentario     observaciones (opcional)
 * @param oficio         OFICIO_EMITIDO: número del oficio de Farmacia; OFICIO_RM: número del oficio de RM
 * @param reportadoA     ENVIADO_RM: persona o área que lo recibió
 * @param medio          ENVIADO_RM: CORREO o FISICO
 * @param correo         ENVIADO_RM: dirección, si medio = CORREO
 * @param montoFinal     OFICIO_RM: monto que decidió RM
 * @param datosDeposito  NOTIFICADA: se enviaron al proveedor los datos para el depósito
 * @param formaPago      PAGADA: DEPOSITO o DESCUENTO_FACTURA
 * @param montoPagado    PAGADA
 * @param referencia     PAGADA: referencia del pago
 * @param cuenta         PAGADA por depósito: cuenta de depósito
 * @param banco          PAGADA por depósito: banco receptor
 * @param factura        PAGADA descontada: número de factura
 * @param motivo         NO_PAGADA (obligación pendiente): por qué no ha pagado
 */
public record AvanceSancion(
        String etapa,
        LocalDate fecha,
        String nombre,
        String oficina,
        Boolean confirmado,
        String comentario,
        String oficio,
        String reportadoA,
        String medio,
        String correo,
        BigDecimal montoFinal,
        Boolean datosDeposito,
        String formaPago,
        BigDecimal montoPagado,
        String referencia,
        String cuenta,
        String banco,
        String factura,
        String motivo
) {}
