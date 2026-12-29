package com.example.backend.contratos.service;

import com.example.backend.usuarios.service.ServicioPermisos;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Condiciones de sanción por contrato (módulo de Contratos de SIGEPA, V97): días máximos que se cobran por atraso y %
 * diario de pena convencional. Si el contrato no tiene valor propio se usa el predeterminado (sancion_parametro). Son
 * datos del hospital: Intelisis no los tiene. Un contrato es empresa + proveedor + número (NoContratoInterno).
 * Los cambia Supervisión (los puestos auxiliares solo consultan: lo revisa JwtAuthenticationFilter).
 */
@Service
public class ServicioCondicionesSancion {

    public static final int DIAS_MINIMO = 1;
    public static final int DIAS_LIMITE = 30;
    private static final BigDecimal CIEN = BigDecimal.valueOf(100);

    private final JdbcTemplate jdbc;

    public ServicioCondicionesSancion(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Condiciones de un contrato. diasPredeterminado / penaPredeterminada: true si usa el valor general. motivo,
     * registradoPor y registradoEn son del último cambio (null si nunca se ha cambiado).
     */
    public record CondicionSancion(String empresa, String proveedor, String proveedorNombre, String contrato,
                                   int diasMaximos, boolean diasPredeterminado, BigDecimal porcentajePena,
                                   boolean penaPredeterminada, String motivo, String registradoPor,
                                   LocalDateTime registradoEn) {}

    /** Valores predeterminados y si el usuario puede cambiarlos. */
    public record Edicion(boolean disponible, int diasPredeterminados, BigDecimal penaGeneral, int diasMinimo,
                          int diasMaximo) {}

    /** diasMaximos / porcentajePena null = volver al predeterminado. motivo obligatorio. */
    public record Cambio(String empresa, String proveedor, String contrato, Integer diasMaximos,
                         BigDecimal porcentajePena, String motivo) {}

    /** Valores propios vigentes de un contrato (null = predeterminado), para el cálculo de sanciones. */
    public record Valores(Integer diasMaximos, BigDecimal porcentajePena) {}

    private record Predeterminados(int dias, BigDecimal pena) {}

    private static final String VALORES = """
            ccs.dias_maximos, ccs.pena_porcentaje, ccs.motivo, u.nombre_completo AS registrado_por, ccs.registrado_en""";

    /** Contratos (uno por empresa y proveedor) con ese número y sus condiciones vigentes. */
    public List<CondicionSancion> delNumero(String contrato) {
        String numero = obligatorio(contrato, "el número de contrato");
        Predeterminados pre = predeterminados();
        return jdbc.query("""
                SELECT k.empresa, k.proveedor, pv.nombre, k.contrato, %s
                FROM (SELECT DISTINCT ISNULL(b.empresa, '') AS empresa, b.proveedor, b.contrato
                      FROM v_contrato b
                      WHERE b.contrato = ? AND b.proveedor IS NOT NULL AND b.estatus IN ('PENDIENTE', 'CONCLUIDO')) k
                LEFT JOIN v_proveedor pv ON pv.proveedor = k.proveedor
                LEFT JOIN contrato_condicion_sancion ccs ON ccs.empresa = k.empresa AND ccs.proveedor = k.proveedor
                                                       AND ccs.contrato = k.contrato AND ccs.baja_en IS NULL
                LEFT JOIN usuario u ON u.id = ccs.registrado_por
                ORDER BY ISNULL(pv.nombre, k.proveedor), k.empresa""".formatted(VALORES),
                (rs, n) -> condicion(rs, pre), numero);
    }

    /** Cambios registrados del contrato, del más reciente al más antiguo (incluye los dados de baja). */
    public List<CondicionSancion> historial(String empresa, String proveedor, String contrato) {
        existente(empresa, proveedor, contrato);
        Predeterminados pre = predeterminados();
        return jdbc.query("""
                SELECT ccs.empresa, ccs.proveedor, pv.nombre, ccs.contrato, %s
                FROM contrato_condicion_sancion ccs
                LEFT JOIN v_proveedor pv ON pv.proveedor = ccs.proveedor
                LEFT JOIN usuario u ON u.id = ccs.registrado_por
                WHERE ccs.empresa = ? AND ccs.proveedor = ? AND ccs.contrato = ?
                ORDER BY ccs.registrado_en DESC, ccs.id DESC""".formatted(VALORES),
                (rs, n) -> condicion(rs, pre), empresa, proveedor, contrato);
    }

    public Edicion edicion(String nombreUsuario) {
        Predeterminados pre = predeterminados();
        List<String> puesto = jdbc.queryForList("SELECT puesto FROM usuario WHERE nombre_usuario = ?", String.class, nombreUsuario);
        // Los auxiliares solo consultan, salvo Contabilidad (Farmacia o Almacén), que lleva los contratos.
        boolean disponible = !puesto.isEmpty()
                && (!ServicioPermisos.soloConsulta(puesto.get(0)) || "AUXILIAR_CONTABILIDAD".equals(puesto.get(0)));
        return new Edicion(disponible, pre.dias(), pre.pena(), DIAS_MINIMO, DIAS_LIMITE);
    }

    /** Da de baja los valores vigentes (si hay) y registra los nuevos; si los dos son null, solo da de baja. */
    @Transactional
    public CondicionSancion cambiar(Cambio cambio, String nombreUsuario) {
        if (cambio == null) {
            throw invalida("Faltan los datos del cambio.");
        }
        String empresa = cambio.empresa() == null ? "" : cambio.empresa().trim();
        String proveedor = obligatorio(cambio.proveedor(), "el proveedor");
        String contrato = obligatorio(cambio.contrato(), "el número de contrato");
        Integer dias = cambio.diasMaximos();
        if (dias != null && (dias < DIAS_MINIMO || dias > DIAS_LIMITE)) {
            throw invalida("Los días máximos de sanción deben estar entre " + DIAS_MINIMO + " y " + DIAS_LIMITE + ".");
        }
        BigDecimal pena = cambio.porcentajePena();
        if (pena != null && (pena.signum() <= 0 || pena.compareTo(CIEN) > 0 || pena.stripTrailingZeros().scale() > 2)) {
            throw invalida("El porcentaje de pena debe ser mayor que 0 y hasta 100, con dos decimales como máximo.");
        }
        String motivo = obligatorio(cambio.motivo(), "el motivo del cambio");
        if (motivo.length() > 500) {
            throw invalida("Escribe el motivo en máximo 500 caracteres.");
        }
        Long usuario = jdbc.queryForList("SELECT id FROM usuario WHERE nombre_usuario = ?", Long.class, nombreUsuario)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Usuario no válido"));

        CondicionSancion actual = existente(empresa, proveedor, contrato);
        boolean mismosDias = actual.diasPredeterminado() ? dias == null : Objects.equals(actual.diasMaximos(), dias);
        boolean mismaPena = actual.penaPredeterminada() ? pena == null : pena != null && actual.porcentajePena().compareTo(pena) == 0;
        if (mismosDias && mismaPena) {
            throw invalida("No hay cambios: el contrato ya tiene esos valores.");
        }
        jdbc.update("""
                UPDATE contrato_condicion_sancion SET baja_en = SYSDATETIME(), baja_por = ?
                WHERE empresa = ? AND proveedor = ? AND contrato = ? AND baja_en IS NULL""",
                usuario, empresa, proveedor, contrato);
        if (dias != null || pena != null) {
            jdbc.update("""
                    INSERT INTO contrato_condicion_sancion (empresa, proveedor, contrato, dias_maximos, pena_porcentaje,
                                                            motivo, registrado_por)
                    VALUES (?, ?, ?, ?, ?, ?, ?)""", empresa, proveedor, contrato, dias, pena, motivo, usuario);
        }
        return existente(empresa, proveedor, contrato);
    }

    /**
     * Valores propios vigentes de todos los contratos, por llave empresa|proveedor|contrato (ver {@link #llave}).
     * Los usa el cálculo de sanciones de Proveedores.
     */
    public Map<String, Valores> vigentes() {
        Map<String, Valores> valores = new HashMap<>();
        jdbc.query("""
                SELECT empresa, proveedor, contrato, dias_maximos, pena_porcentaje
                FROM contrato_condicion_sancion WHERE baja_en IS NULL""", rs -> {
            // wasNull() se lee justo después de getInt: cualquier otra lectura de la fila lo cambia.
            int leido = rs.getInt(4);
            Integer dias = rs.wasNull() ? null : leido;
            valores.put(llave(rs.getString(1), rs.getString(2), rs.getString(3)), new Valores(dias, rs.getBigDecimal(5)));
        });
        return valores;
    }

    public static String llave(String empresa, String proveedor, String contrato) {
        return (empresa == null ? "" : empresa.trim()) + "|" + (proveedor == null ? "" : proveedor.trim()) + "|"
                + (contrato == null ? "" : contrato.trim());
    }

    private CondicionSancion existente(String empresa, String proveedor, String contrato) {
        return delNumero(contrato).stream()
                .filter(c -> c.empresa().equals(empresa == null ? "" : empresa) && c.proveedor().equals(proveedor))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "No existe el contrato " + contrato + " del proveedor " + proveedor + "."));
    }

    private Predeterminados predeterminados() {
        Map<String, String> v = new HashMap<>();
        jdbc.query("SELECT clave, valor FROM sancion_parametro", rs -> { v.put(rs.getString(1), rs.getString(2).trim()); });
        return new Predeterminados(Integer.parseInt(v.getOrDefault("sanciones.dias_maximos", "4")),
                new BigDecimal(v.getOrDefault("sanciones.pena_porcentaje", "2.5")));
    }

    private static CondicionSancion condicion(ResultSet rs, Predeterminados pre) throws SQLException {
        int dias = rs.getInt("dias_maximos");
        boolean sinDias = rs.wasNull();
        BigDecimal pena = rs.getBigDecimal("pena_porcentaje");
        Timestamp en = rs.getTimestamp("registrado_en");
        return new CondicionSancion(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                sinDias ? pre.dias() : dias, sinDias, pena == null ? pre.pena() : pena, pena == null,
                rs.getString("motivo"), rs.getString("registrado_por"), en == null ? null : en.toLocalDateTime());
    }

    private static String obligatorio(String valor, String nombre) {
        if (valor == null || valor.isBlank()) {
            throw invalida("Falta " + nombre + ".");
        }
        return valor.trim();
    }

    private static ResponseStatusException invalida(String mensaje) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, mensaje);
    }
}
