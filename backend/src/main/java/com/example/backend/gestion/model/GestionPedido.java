package com.example.backend.gestion.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Gestión (alta, cambio y baja) de pedidos, como en SIGEPA (PR #32). origen: 'ERP' = de Intelisis, solo lectura;
 * 'SISTEMA' = capturado en la plataforma (pedido_sistema, V102). Un pedido propio puede consumir medicinas de un contrato
 * de Intelisis o propio: solo se escribe el pedido, nunca el contrato.
 *
 * Diferencia con SIGEPA: el contrato viaja como clave (empresa|proveedor|número) y la medicina de la bolsa como
 * partidaId = "compraIdDeLaBolsa|clave".
 */
public final class GestionPedido {

    private GestionPedido() {}

    /** Pedido completo para el editor. id = compra_id (de Intelisis o de pedido_sistema). */
    public record Detalle(long id, String origen, String folio, String contratoClave, String contrato,
            String contratoOrigen, String proveedor, String proveedorClave, String noProcedimiento, String estatus,
            LocalDate fechaEmision, LocalDate fechaRequerida, LocalDate fechaEntrega, LocalDate fechaConclusion,
            BigDecimal importe, String proyecto, String tipoLicitacion, LocalDateTime creadoEn, String creadoPor,
            LocalDateTime modificadoEn, String modificadoPor, List<Renglon> renglones) {}

    public record Renglon(long id, String partidaId, String clave, String descripcion, String unidad,
            BigDecimal cantidad, BigDecimal costo, String ordenSuministro, String origen) {}

    /** Cuerpo para crear o cambiar un pedido propio, con todos sus renglones. */
    public record PedidoCompleto(String contratoClave, String folio, String noProcedimiento, String estatus,
            LocalDate fechaEmision, LocalDate fechaRequerida, LocalDate fechaEntrega, LocalDate fechaConclusion,
            String proyecto, String tipoLicitacion, List<RenglonCompleto> renglones) {}

    /** id nulo = renglón nuevo. La medicina, la unidad y el costo salen de la partida del contrato. */
    public record RenglonCompleto(Long id, String partidaId, BigDecimal cantidad, String ordenSuministro) {}

    /** Pedido propio PENDIENTE de un contrato: mientras exista no se puede hacer otro pedido de ese contrato. */
    public record EnCurso(long id, String folio, String estatus, LocalDate fechaEmision) {}

    /** Contrato elegible: tiene periodos PENDIENTE o CONCLUIDO con medicinas. */
    public record ContratoOpcion(String clave, String numero, String proveedor, String proveedorClave, String origen,
            Integer ejercicioMin, Integer ejercicioMax) {}

    /** Medicina de una bolsa que el pedido puede consumir; pedido = lo ya pedido por otros pedidos vigentes. */
    public record PartidaOpcion(String id, long periodoId, String periodo, Integer ejercicio, String noProcedimiento,
            String clave, String descripcion, String unidad, Integer minimo, Integer maximo, BigDecimal costo,
            BigDecimal pedido, String partida, String origen) {}
}
