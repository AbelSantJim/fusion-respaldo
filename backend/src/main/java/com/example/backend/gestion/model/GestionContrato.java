package com.example.backend.gestion.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Gestión (alta, cambio y baja) de contratos, como en SIGEPA (PR #32). origen: 'ERP' = de Intelisis, solo lectura;
 * 'SISTEMA' = capturado en la plataforma (contrato_sistema, V102).
 *
 * Diferencia con SIGEPA: el contrato se identifica con clave = empresa|proveedor|número (en Intelisis no hay un id
 * estable) y la medicina con su clave del catálogo. Un contrato propio además tiene id (el de contrato_sistema).
 */
public final class GestionContrato {

    private GestionContrato() {}

    /** Fila del listado: un contrato con todos sus periodos. id = el de contrato_sistema (null si es del ERP). */
    public record Resumen(String clave, Integer id, String numero, String proveedorClave, String proveedor,
            String empresa, String origen, String observaciones, int periodos, Integer ejercicioMin,
            Integer ejercicioMax, int medicinas, BigDecimal importeMaximo) {}

    public record Detalle(Resumen contrato, LocalDateTime creadoEn, String creadoPor, LocalDateTime modificadoEn,
            String modificadoPor, List<Periodo> periodos) {}

    /** Un periodo (bolsa). id = compra_id (de Intelisis o de contrato_sistema_periodo). tipo: ABIERTO, PLURIANUAL... */
    public record Periodo(long id, String tipo, String tipoMov, Integer ejercicio, String noProcedimiento,
            String estatus, LocalDate fechaEmision, LocalDate vigenteA, String origen, String folio,
            List<Partida> partidas) {}

    /** id = el de contrato_sistema_partida (null si es del ERP). */
    public record Partida(Long id, String clave, String descripcion, String unidad, Integer minimo, Integer maximo,
            BigDecimal costo, String origen) {}

    /**
     * Captura completa de un contrato propio: datos generales, un periodo por ejercicio y las medicinas de cada uno.
     * id nulo = nuevo; con id = ya existe y se actualiza.
     */
    public record ContratoCompleto(String proveedorClave, String numero, String observaciones,
            List<PeriodoCompleto> periodos) {}

    public record PeriodoCompleto(Long id, String tipo, Integer ejercicio, String noProcedimiento, String estatus,
            LocalDate fechaEmision, LocalDate vigenteA, List<PartidaCompleta> partidas) {}

    public record PartidaCompleta(Long id, String clave, String unidad, Integer minimo, Integer maximo,
            BigDecimal costo) {}

    public record ProveedorOpcion(String clave, String nombre, String origen) {}

    public record MedicamentoOpcion(String clave, String descripcion, String unidad) {}
}
