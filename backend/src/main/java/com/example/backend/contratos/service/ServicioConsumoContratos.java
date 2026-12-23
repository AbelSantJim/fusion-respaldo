package com.example.backend.contratos.service;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static com.example.backend.contratos.service.ServicioPartidasContrato.BOLSA_VALIDA;
import static com.example.backend.contratos.service.ServicioPartidasContrato.cero;
import static com.example.backend.contratos.service.ServicioPartidasContrato.entero;
import static com.example.backend.contratos.service.ServicioPartidasContrato.fecha;

/**
 * Consumo de contratos (módulo de Contratos de SIGEPA, V90): lo recibido contra los mínimos y máximos de cada bolsa, solo
 * de medicinas (partida 25301). Dos vistas: por periodo (cada bolsa por separado, sin sumar años) y por contrato (número +
 * proveedor, con todas sus bolsas sumadas, como el Excel de seguimiento). El consumo es solo lo recibido (entradas
 * concluidas); lo en tránsito se muestra aparte y no cuenta.
 * <p>
 * Lee todas las bolsas de medicinas de la ventana de la sincronización (ejercicio anterior y actual) y filtra en memoria.
 */
@Service
public class ServicioConsumoContratos {

    private static final String MEDICINA = "'25301'";
    private static final Set<String> TIPOS = Set.of("Contrato Abierto", "Plurianual", "Ampliacion Contrato", "Contrato");
    private static final BigDecimal CIEN = BigDecimal.valueOf(100);
    private static final int PERIODOS_MAXIMOS = 50;

    private final JdbcTemplate jdbc;

    public ServicioConsumoContratos(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Filtros opcionales. consumoDesde incluido (≥) y consumoHasta sin incluir (<), sobre el % consumido redondeado. */
    public record Filtro(String busqueda, String proveedor, Integer ejercicio, String tipo, Integer consumoDesde,
                         Integer consumoHasta) {
        public Filtro {
            busqueda = limpio(busqueda);
            proveedor = limpio(proveedor);
            tipo = limpio(tipo);
        }
    }

    public record Periodo(int id, String tipo, String folio, Integer ejercicio) {}

    /** Una bolsa con su consumo (vista por periodo). Mismos campos que ContratoTemporalResumen de SIGEPA. */
    public record ResumenPeriodo(int id, String tipo, String folio, String numeroContrato, String noProcedimiento,
                                 String proveedor, String proveedorNombre, Integer ejercicio, String estatus,
                                 LocalDate fechaEmision, LocalDate vigenteA, int medicinas, BigDecimal importeMinimo,
                                 BigDecimal importeMaximo, BigDecimal importePedido, BigDecimal importeRecibido,
                                 BigDecimal importeEnTransito, BigDecimal porcentajeConsumido,
                                 BigDecimal porcentajeConsumoTotal, int medicinasBajoMinimo, int medicinasSinSaldo,
                                 LocalDate ultimaRecepcion) {}

    /** Un contrato con todas sus bolsas sumadas (vista por contrato). Mismos campos que ContratoGlobalTemporal. */
    public record ResumenContrato(String numeroContrato, String noProcedimiento, String proveedor,
                                  String proveedorNombre, List<Integer> ejercicios, List<Periodo> periodos,
                                  int medicinas, BigDecimal importeMinimo, BigDecimal importeMaximo,
                                  BigDecimal importePedido, BigDecimal importeRecibido, BigDecimal importeEnTransito,
                                  BigDecimal porcentajeConsumido, BigDecimal porcentajeConsumoTotal,
                                  LocalDate ultimaRecepcion) {}

    /** Una medicina de una bolsa con su consumo. */
    public record Articulo(String articulo, String descripcion, String claveCucop, String unidad, int minimo, int maximo,
                           BigDecimal costo, BigDecimal pedido, BigDecimal recibido, BigDecimal enTransito,
                           BigDecimal disponible, BigDecimal porcentajeConsumido, boolean cumpleMinimo,
                           BigDecimal importeMaximo, BigDecimal importeRecibido) {}

    /** Una medicina con todas las bolsas del contrato sumadas. */
    public record ArticuloGlobal(String articulo, String descripcion, String claveCucop, String unidad,
                                 List<Periodo> periodos, int minimo, int maximo, BigDecimal costo, BigDecimal pedido,
                                 BigDecimal recibido, BigDecimal enTransito, BigDecimal disponible,
                                 BigDecimal porcentajeConsumido, BigDecimal porcentajeConsumoTotal,
                                 boolean cumpleMinimo, BigDecimal importeMinimo, BigDecimal importeMaximo,
                                 BigDecimal importeRecibido, BigDecimal importePedido) {}

    /** Un renglón de pedido que consume la medicina; la suma cuadra con la fila de la medicina en el detalle. */
    public record PedidoArticulo(int pedidoId, String folio, String estatus, LocalDate fechaEmision,
                                 LocalDate fechaRequerida, String ordenSuministro, Periodo periodo, BigDecimal pedido,
                                 BigDecimal recibido, BigDecimal enTransito, LocalDate ultimaRecepcion) {}

    public record ProveedorOpcion(String clave, String nombre) {}

    private record Encabezado(int id, String tipo, String folio, String numero, String procedimiento, String proveedor,
                              String proveedorNombre, Integer ejercicio, String estatus, LocalDate fechaEmision,
                              LocalDate vigenteA) {}

    private record Renglon(int bolsa, String articulo, String descripcion, String cucop, String unidad, int minimo,
                           int maximo, BigDecimal costo, BigDecimal pedido, BigDecimal recibido) {}

    /** Lo que se lee de la base en cada consulta. */
    private record Datos(List<Encabezado> bolsas, Map<Integer, List<Renglon>> renglones, Map<Integer, LocalDate> ultimas) {}

    // ------------------------------------------------------------------ Vista por periodo

    /** Bolsas que cumplen los filtros: del ejercicio más reciente al más antiguo y, en cada año, por número de contrato. */
    public List<ResumenPeriodo> periodos(Filtro filtro) {
        validar(filtro, true);
        Datos d = leer();
        return d.bolsas().stream()
                .filter(b -> cumple(b, filtro, d))
                .map(b -> resumir(b, articulos(d.renglones().getOrDefault(b.id(), List.of())), d.ultimas().get(b.id())))
                .filter(r -> enRango(r.porcentajeConsumido(), filtro))
                .sorted(Comparator.comparing(ResumenPeriodo::ejercicio, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(ResumenPeriodo::numeroContrato, Comparator.nullsFirst(COMO_SQL))
                        .thenComparing(ResumenPeriodo::fechaEmision, Comparator.nullsFirst(Comparator.naturalOrder()))
                        .thenComparing(ResumenPeriodo::id))
                .toList();
    }

    /** Medicinas de una bolsa con su consumo; 404 si no existe o no tiene medicinas. */
    public List<Articulo> articulos(int id) {
        Datos d = leer();
        if (d.bolsas().stream().noneMatch(b -> b.id() == id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No existe un contrato de medicinas con id " + id);
        }
        return articulos(d.renglones().getOrDefault(id, List.of()));
    }

    // ------------------------------------------------------------------ Vista por contrato

    /**
     * Contratos (número + proveedor) con al menos una bolsa que cumple los filtros (sin el tipo), con TODAS sus bolsas
     * sumadas. El rango de consumo se revisa sobre el contrato completo. Del que empezó más recientemente al más antiguo.
     */
    public List<ResumenContrato> contratos(Filtro filtro) {
        validar(filtro, false);
        Filtro sinTipo = new Filtro(filtro.busqueda(), filtro.proveedor(), filtro.ejercicio(), null, null, null);
        Datos d = leer();
        Map<String, List<Encabezado>> porContrato = porContrato(d.bolsas());
        List<ResumenContrato> resultado = new ArrayList<>();
        // inicio: el ejercicio más antiguo de las bolsas que cumplen los filtros (orden de SIGEPA)
        Map<ResumenContrato, Integer> inicio = new HashMap<>();
        porContrato.forEach((k, bolsas) -> {
            List<Encabezado> cumplen = bolsas.stream().filter(b -> cumple(b, sinTipo, d)).toList();
            if (cumplen.isEmpty()) {
                return;
            }
            ResumenContrato r = resumirContrato(bolsas, articulosGlobal(bolsas, d.renglones()), d.ultimas());
            if (enRango(r.porcentajeConsumido(), filtro)) {
                resultado.add(r);
                inicio.put(r, cumplen.stream().map(Encabezado::ejercicio).filter(Objects::nonNull).min(Integer::compare).orElse(null));
            }
        });
        resultado.sort(Comparator.<ResumenContrato, Integer>comparing(inicio::get, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(ResumenContrato::numeroContrato, COMO_SQL)
                .thenComparing(ResumenContrato::proveedor, Comparator.nullsFirst(COMO_SQL)));
        return resultado;
    }

    /** Medicinas de un contrato con todas sus bolsas sumadas. proveedor es opcional (solo si el número se repite). */
    public List<ArticuloGlobal> articulosContrato(String numeroContrato, String proveedor) {
        String numero = ServicioPartidasContrato.obligatorio(numeroContrato);
        Datos d = leer();
        List<Encabezado> bolsas = d.bolsas().stream()
                .filter(b -> numero.equals(b.numero()))
                .filter(b -> proveedor == null || proveedor.isBlank() || proveedor.trim().equals(b.proveedor()))
                .sorted(ORDEN_EN_CONTRATO)
                .toList();
        if (bolsas.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No existe un contrato de medicinas con número " + numero);
        }
        return articulosGlobal(bolsas, d.renglones());
    }

    // ------------------------------------------------------------------ Pedidos de una medicina

    /** Renglones de pedido (no cancelados ni sin afectar) de una medicina en las bolsas indicadas. */
    public List<PedidoArticulo> pedidosDeArticulo(List<Integer> periodos, String articulo) {
        if (articulo == null || articulo.isBlank()) {
            throw invalida("Falta la clave de la medicina");
        }
        if (periodos == null || periodos.isEmpty()) {
            throw invalida("Falta al menos un periodo del contrato");
        }
        if (periodos.size() > PERIODOS_MAXIMOS) {
            throw invalida("Se aceptan como máximo " + PERIODOS_MAXIMOS + " periodos");
        }
        List<Integer> ids = List.copyOf(Set.copyOf(periodos));
        List<Object> params = new ArrayList<>(ids);
        params.add(articulo.trim());
        return jdbc.query("""
                SELECT p.compra_id, p.mov_id, p.estatus, p.fecha_emision, p.fecha_requerida, pp.orden_suministro,
                       b.compra_id AS bolsa, b.mov, b.mov_id AS folio_bolsa, b.ejercicio,
                       pp.cantidad - ISNULL(pp.cancelada, 0) AS pedido, v.recibido, v.ultima_recepcion
                FROM intelisis_contrato b
                JOIN intelisis_pedido_partida pp ON pp.contrato_compra_id = b.compra_id
                JOIN intelisis_pedido p ON p.compra_id = pp.compra_id AND p.estatus NOT IN ('CANCELADO', 'SINAFECTAR')
                JOIN v_pedido_partida_recibido v ON v.compra_id = pp.compra_id AND v.renglon = pp.renglon
                WHERE b.compra_id IN (%s) AND pp.clave = ?
                ORDER BY p.fecha_emision DESC, p.mov_id DESC, pp.renglon"""
                        .formatted(String.join(",", Collections.nCopies(ids.size(), "?"))),
                (rs, n) -> {
                    BigDecimal pedido = cero(rs.getBigDecimal(11));
                    BigDecimal recibido = cero(rs.getBigDecimal(12));
                    return new PedidoArticulo(rs.getInt(1), rs.getString(2), rs.getString(3), fecha(rs, 4), fecha(rs, 5),
                            rs.getString(6), new Periodo(rs.getInt(7), rs.getString(8), rs.getString(9), entero(rs, 10)),
                            cantidad(pedido), cantidad(recibido), cantidad(pedido.subtract(recibido).max(BigDecimal.ZERO)),
                            fecha(rs, 13));
                }, params.toArray());
    }

    // ------------------------------------------------------------------ Catálogos

    public List<ProveedorOpcion> proveedores() {
        Datos d = leer();
        Map<String, String> proveedores = new LinkedHashMap<>();
        d.bolsas().forEach(b -> proveedores.putIfAbsent(b.proveedor(), b.proveedorNombre()));
        return proveedores.entrySet().stream()
                .map(e -> new ProveedorOpcion(e.getKey(), e.getValue()))
                .sorted(Comparator.comparing(p -> p.nombre() == null ? p.clave() : p.nombre()))
                .toList();
    }

    public List<Integer> ejercicios() {
        return leer().bolsas().stream().map(Encabezado::ejercicio).filter(Objects::nonNull).distinct()
                .sorted(Comparator.reverseOrder()).toList();
    }

    // ------------------------------------------------------------------ Lectura

    /** Bolsas vigentes o concluidas con al menos una medicina, sus medicinas con el consumo y su última recepción. */
    private Datos leer() {
        List<Encabezado> bolsas = jdbc.query("""
                SELECT b.compra_id, b.mov, b.mov_id, b.contrato, b.no_procedimiento, b.proveedor, pv.nombre, b.ejercicio,
                       b.estatus, b.fecha_emision, b.vigente_a
                FROM intelisis_contrato b
                LEFT JOIN intelisis_proveedor pv ON pv.proveedor = b.proveedor
                WHERE %s AND EXISTS (SELECT 1 FROM intelisis_contrato_partida x
                                     WHERE x.compra_id = b.compra_id AND x.partida = %s)""".formatted(BOLSA_VALIDA, MEDICINA),
                (rs, n) -> new Encabezado(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getString(6), rs.getString(7), entero(rs, 8), rs.getString(9), fecha(rs, 10), fecha(rs, 11)));

        Map<Integer, List<Renglon>> renglones = new HashMap<>();
        jdbc.query("""
                SELECT cp.compra_id, cp.clave, cp.descripcion, cp.cucop, cp.unidad, ISNULL(cp.minimo, 0), ISNULL(cp.maximo, 0),
                       cp.costo, v.pedido, v.recibido
                FROM intelisis_contrato b
                JOIN intelisis_contrato_partida cp ON cp.compra_id = b.compra_id AND cp.partida = %s
                JOIN v_consumo_contrato_partida v ON v.compra_id = cp.compra_id AND v.renglon = cp.renglon
                WHERE %s
                ORDER BY cp.compra_id, cp.renglon""".formatted(MEDICINA, BOLSA_VALIDA),
                rs -> {
                    renglones.computeIfAbsent(rs.getInt(1), k -> new ArrayList<>()).add(new Renglon(rs.getInt(1),
                            rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getBigDecimal(6).intValue(),
                            rs.getBigDecimal(7).intValue(), cero(rs.getBigDecimal(8)), cero(rs.getBigDecimal(9)),
                            cero(rs.getBigDecimal(10))));
                });

        // Última recepción de la bolsa: la entrada concluida más reciente (con cantidad) de medicinas de sus pedidos.
        Map<Integer, LocalDate> ultimas = new HashMap<>();
        jdbc.query("""
                SELECT pp.contrato_compra_id, MAX(ep.fecha_emision)
                FROM intelisis_pedido_partida pp
                JOIN intelisis_pedido p ON p.compra_id = pp.compra_id AND p.estatus NOT IN ('CANCELADO', 'SINAFECTAR')
                JOIN intelisis_contrato_partida cp ON cp.compra_id = pp.contrato_compra_id AND cp.clave = pp.clave
                                                  AND cp.partida = %s
                JOIN intelisis_entrada_pedido ep ON ep.pedido_compra_id = pp.compra_id AND ep.clave = pp.clave
                WHERE ep.cantidad > 0
                GROUP BY pp.contrato_compra_id""".formatted(MEDICINA),
                rs -> { ultimas.put(rs.getInt(1), fecha(rs, 2)); });
        return new Datos(bolsas, renglones, ultimas);
    }

    // ------------------------------------------------------------------ Filtros

    private static boolean cumple(Encabezado b, Filtro f, Datos d) {
        if (f.proveedor() != null && !f.proveedor().equals(b.proveedor())) return false;
        if (f.ejercicio() != null && !f.ejercicio().equals(b.ejercicio())) return false;
        if (f.tipo() != null && !f.tipo().equals(b.tipo())) return false;
        if (f.busqueda() == null) return true;
        String texto = f.busqueda().toLowerCase(Locale.ROOT);
        if (contiene(b.numero(), texto) || contiene(b.folio(), texto) || contiene(b.procedimiento(), texto)
                || contiene(b.proveedor(), texto) || contiene(b.proveedorNombre(), texto)) {
            return true;
        }
        return d.renglones().getOrDefault(b.id(), List.of()).stream()
                .anyMatch(r -> contiene(r.articulo(), texto) || contiene(r.descripcion(), texto));
    }

    private static boolean contiene(String valor, String texto) {
        return valor != null && valor.toLowerCase(Locale.ROOT).contains(texto);
    }

    private static boolean enRango(BigDecimal porcentaje, Filtro f) {
        if (f.consumoDesde() != null && porcentaje.compareTo(BigDecimal.valueOf(f.consumoDesde())) < 0) return false;
        return f.consumoHasta() == null || porcentaje.compareTo(BigDecimal.valueOf(f.consumoHasta())) < 0;
    }

    private static void validar(Filtro f, boolean conTipo) {
        if (conTipo && f.tipo() != null && !TIPOS.contains(f.tipo())) {
            throw invalida("Tipo no válido: '" + f.tipo() + "'. Valores permitidos: " + TIPOS);
        }
        Integer desde = f.consumoDesde();
        Integer hasta = f.consumoHasta();
        if (desde != null && (desde < 0 || desde > 100)) throw invalida("El consumo desde debe estar entre 0 y 100");
        if (hasta != null && (hasta < 1 || hasta > 100)) throw invalida("El consumo hasta debe estar entre 1 y 100");
        if (desde != null && hasta != null && desde >= hasta) {
            throw invalida("El consumo desde debe ser menor que el consumo hasta");
        }
    }

    // ------------------------------------------------------------------ Cálculo

    /**
     * Orden de textos como el ORDER BY de SIGEPA (intercalación Modern_Spanish_CI_AS): sin distinguir mayúsculas y sin
     * tomar en cuenta los guiones ("IB--HRAEO-57" va junto a "IB-HRAEO-..."); en empate, el texto completo.
     */
    static final Comparator<String> COMO_SQL = Comparator
            .comparing((String t) -> t.replace("-", "").replace("'", "").toLowerCase(Locale.ROOT))
            .thenComparing(Comparator.naturalOrder());

    private static final Comparator<Encabezado> ORDEN_EN_CONTRATO =
            Comparator.comparing(Encabezado::ejercicio, Comparator.nullsFirst(Comparator.naturalOrder()))
                    .thenComparing(Encabezado::fechaEmision, Comparator.nullsFirst(Comparator.naturalOrder()))
                    .thenComparing(Encabezado::id);

    /** Bolsas con número agrupadas por número + proveedor, cada grupo ordenado por ejercicio. */
    private static Map<String, List<Encabezado>> porContrato(List<Encabezado> bolsas) {
        Map<String, List<Encabezado>> grupos = bolsas.stream()
                .filter(b -> b.numero() != null)
                .collect(Collectors.groupingBy(b -> b.numero() + "\u0000" + b.proveedor(), LinkedHashMap::new, Collectors.toList()));
        grupos.values().forEach(l -> l.sort(ORDEN_EN_CONTRATO));
        return grupos;
    }

    private static List<Articulo> articulos(List<Renglon> renglones) {
        return renglones.stream().map(ServicioConsumoContratos::calcular).toList();
    }

    private static Articulo calcular(Renglon r) {
        BigDecimal maximo = BigDecimal.valueOf(r.maximo());
        BigDecimal pedido = cantidad(r.pedido());
        BigDecimal recibido = cantidad(r.recibido());
        return new Articulo(r.articulo(), r.descripcion(), r.cucop(), r.unidad(), r.minimo(), r.maximo(),
                importe(r.costo()), pedido, recibido, pedido.subtract(recibido).max(BigDecimal.ZERO), maximo.subtract(pedido),
                porcentaje(recibido, maximo), recibido.compareTo(BigDecimal.valueOf(r.minimo())) >= 0,
                importe(r.costo().multiply(maximo)), importe(r.costo().multiply(r.recibido())));
    }

    private static ResumenPeriodo resumir(Encabezado e, List<Articulo> articulos, LocalDate ultimaRecepcion) {
        BigDecimal minimo = BigDecimal.ZERO;
        BigDecimal maximo = BigDecimal.ZERO;
        BigDecimal pedido = BigDecimal.ZERO;
        BigDecimal recibido = BigDecimal.ZERO;
        int bajoMinimo = 0;
        int sinSaldo = 0;
        for (Articulo a : articulos) {
            minimo = minimo.add(a.costo().multiply(BigDecimal.valueOf(a.minimo())));
            maximo = maximo.add(a.importeMaximo());
            pedido = pedido.add(a.costo().multiply(a.pedido()));
            recibido = recibido.add(a.importeRecibido());
            if (!a.cumpleMinimo()) bajoMinimo++;
            if (a.disponible().signum() <= 0) sinSaldo++;
        }
        return new ResumenPeriodo(e.id(), e.tipo(), e.folio(), e.numero(), e.procedimiento(), e.proveedor(),
                e.proveedorNombre(), e.ejercicio(), e.estatus(), e.fechaEmision(), e.vigenteA(), articulos.size(),
                importe(minimo), importe(maximo), importe(pedido), importe(recibido),
                importe(pedido.subtract(recibido).max(BigDecimal.ZERO)), porcentaje(recibido, maximo),
                porcentaje(pedido, maximo), bajoMinimo, sinSaldo, ultimaRecepcion);
    }

    private static List<ArticuloGlobal> articulosGlobal(List<Encabezado> bolsas, Map<Integer, List<Renglon>> renglones) {
        Map<String, List<Object[]>> porArticulo = new LinkedHashMap<>();
        for (Encabezado b : bolsas) {
            Periodo periodo = new Periodo(b.id(), b.tipo(), b.folio(), b.ejercicio());
            for (Renglon r : renglones.getOrDefault(b.id(), List.of())) {
                porArticulo.computeIfAbsent(r.articulo(), k -> new ArrayList<>()).add(new Object[]{periodo, calcular(r)});
            }
        }
        return porArticulo.values().stream().map(ServicioConsumoContratos::sumar).toList();
    }

    /** Suma por medicina las bolsas del contrato; el costo y los textos son los de la bolsa más reciente. */
    private static ArticuloGlobal sumar(List<Object[]> partes) {
        Articulo ultimo = (Articulo) partes.get(partes.size() - 1)[1];
        int minimo = 0;
        int maximo = 0;
        BigDecimal pedido = BigDecimal.ZERO;
        BigDecimal recibido = BigDecimal.ZERO;
        BigDecimal importeMinimo = BigDecimal.ZERO;
        BigDecimal importeMaximo = BigDecimal.ZERO;
        BigDecimal importeRecibido = BigDecimal.ZERO;
        BigDecimal importePedido = BigDecimal.ZERO;
        List<Periodo> periodos = new ArrayList<>();
        for (Object[] p : partes) {
            periodos.add((Periodo) p[0]);
            Articulo a = (Articulo) p[1];
            importePedido = importePedido.add(a.costo().multiply(a.pedido()));
            minimo += a.minimo();
            importeMinimo = importeMinimo.add(a.costo().multiply(BigDecimal.valueOf(a.minimo())));
            maximo += a.maximo();
            pedido = pedido.add(a.pedido());
            recibido = recibido.add(a.recibido());
            importeMaximo = importeMaximo.add(a.importeMaximo());
            importeRecibido = importeRecibido.add(a.importeRecibido());
        }
        BigDecimal max = BigDecimal.valueOf(maximo);
        return new ArticuloGlobal(ultimo.articulo(), ultimo.descripcion(), ultimo.claveCucop(), ultimo.unidad(), periodos,
                minimo, maximo, ultimo.costo(), cantidad(pedido), cantidad(recibido),
                cantidad(pedido.subtract(recibido).max(BigDecimal.ZERO)), cantidad(max.subtract(pedido)),
                porcentaje(recibido, max), porcentaje(pedido, max), recibido.compareTo(BigDecimal.valueOf(minimo)) >= 0,
                importe(importeMinimo), importe(importeMaximo), importe(importeRecibido), importe(importePedido));
    }

    private static ResumenContrato resumirContrato(List<Encabezado> bolsas, List<ArticuloGlobal> articulos,
                                                   Map<Integer, LocalDate> ultimas) {
        Encabezado primera = bolsas.get(0);
        BigDecimal minimo = BigDecimal.ZERO;
        BigDecimal maximo = BigDecimal.ZERO;
        BigDecimal pedido = BigDecimal.ZERO;
        BigDecimal recibido = BigDecimal.ZERO;
        for (ArticuloGlobal a : articulos) {
            minimo = minimo.add(a.importeMinimo());
            maximo = maximo.add(a.importeMaximo());
            pedido = pedido.add(a.importePedido());
            recibido = recibido.add(a.importeRecibido());
        }
        String nombre = bolsas.stream().map(Encabezado::proveedorNombre).filter(Objects::nonNull).findFirst().orElse(null);
        String procedimiento = bolsas.stream().map(Encabezado::procedimiento).filter(v -> v != null && !v.isBlank())
                .findFirst().orElse(null);
        LocalDate ultima = bolsas.stream().map(b -> ultimas.get(b.id())).filter(Objects::nonNull)
                .max(LocalDate::compareTo).orElse(null);
        return new ResumenContrato(primera.numero(), procedimiento, primera.proveedor(), nombre,
                bolsas.stream().map(Encabezado::ejercicio).filter(Objects::nonNull).distinct().sorted().toList(),
                bolsas.stream().map(b -> new Periodo(b.id(), b.tipo(), b.folio(), b.ejercicio())).toList(),
                articulos.size(), importe(minimo), importe(maximo), importe(pedido), importe(recibido),
                importe(pedido.subtract(recibido).max(BigDecimal.ZERO)), porcentaje(recibido, maximo),
                porcentaje(pedido, maximo), ultima);
    }

    private static BigDecimal cantidad(BigDecimal valor) {
        return valor.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
    }

    private static BigDecimal importe(BigDecimal valor) {
        return valor.setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal porcentaje(BigDecimal parte, BigDecimal total) {
        return total.signum() == 0 ? BigDecimal.ZERO : parte.multiply(CIEN).divide(total, 1, RoundingMode.HALF_UP);
    }

    private static String limpio(String valor) {
        return valor == null || valor.isBlank() ? null : valor.trim();
    }

    private static ResponseStatusException invalida(String mensaje) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, mensaje);
    }
}
