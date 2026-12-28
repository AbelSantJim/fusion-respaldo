package com.example.backend.gestion.service;

import static com.example.backend.gestion.service.Textos.texto;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.example.backend.gestion.model.GestionContrato.ContratoCompleto;
import com.example.backend.gestion.model.GestionContrato.Detalle;
import com.example.backend.gestion.model.GestionContrato.MedicamentoOpcion;
import com.example.backend.gestion.model.GestionContrato.PartidaCompleta;
import com.example.backend.gestion.model.GestionContrato.PeriodoCompleto;
import com.example.backend.gestion.model.GestionContrato.ProveedorOpcion;
import com.example.backend.gestion.model.GestionContrato.Resumen;
import com.example.backend.gestion.repository.GestionContratoRepository;
import com.example.backend.gestion.repository.GestionContratoRepository.Llave;
import com.example.backend.sanciones.excepcion.ConflictoException;
import com.example.backend.sanciones.excepcion.RecursoNoEncontradoException;
import com.example.backend.sanciones.excepcion.SolicitudInvalidaException;

/**
 * Contratos propios (SIGEPA, PR #32): se capturan completos (datos generales, un periodo por ejercicio y sus medicinas)
 * en una sola transacción. Los de Intelisis se consultan pero no se editan.
 */
@Service
public class GestionContratoService {

    private static final Set<String> TIPOS = GestionContratoRepository.MOV_DE_TIPO.keySet();
    private static final Set<String> ESTATUS = Set.of("BORRADOR", "PENDIENTE", "CONCLUIDO", "CANCELADO");
    private static final String SOLO_LECTURA = "Este contrato viene del ERP (Intelisis) y es de solo lectura: "
            + "no se puede editar ni dar de baja desde la plataforma.";

    private final GestionContratoRepository repo;
    private final TransactionTemplate transaccion;
    private final UsuarioSesion usuarios;

    public GestionContratoService(GestionContratoRepository repo, TransactionTemplate transaccion,
                                  UsuarioSesion usuarios) {
        this.repo = repo;
        this.transaccion = transaccion;
        this.usuarios = usuarios;
    }

    // ------------------------------------------------------------------ Consulta

    public List<Resumen> listar(String busqueda, String origen) {
        String o = origen == null || origen.isBlank() ? null : origen.trim().toUpperCase();
        if (o != null && !o.equals("ERP") && !o.equals("SISTEMA")) {
            throw new SolicitudInvalidaException("'origen' debe ser ERP o SISTEMA");
        }
        return repo.listar(Textos.busqueda(busqueda), o);
    }

    /** clave = empresa|proveedor|número. */
    public Detalle detalle(String clave) {
        Llave l = llave(clave);
        return repo.detalle(repo.resumen(l).orElseThrow(() ->
                new RecursoNoEncontradoException("No existe el contrato " + l.numero())));
    }

    public List<ProveedorOpcion> proveedores(String busqueda) {
        return repo.proveedores(busqueda == null ? "" : busqueda.trim());
    }

    public List<MedicamentoOpcion> medicamentos(String busqueda) {
        return repo.medicamentos(busqueda == null ? "" : busqueda.trim());
    }

    // ------------------------------------------------------------------ Contrato

    /** Crea el contrato con todos sus periodos y partidas, o nada. Devuelve su detalle. */
    public Detalle crear(ContratoCompleto d, String usuario) {
        ContratoCompleto v = validar(d, 0);
        long u = usuarios.id(usuario);
        Llave l = new Llave(repo.empresa(), v.proveedorClave(), v.numero());
        try {
            transaccion.executeWithoutResult(st -> {
                int id = repo.crear(l, v.observaciones(), u);
                for (PeriodoCompleto p : v.periodos()) guardarPeriodo(id, p, u);
            });
        } catch (DuplicateKeyException ex) {
            throw new ConflictoException("Alguien más acaba de capturar un contrato con el número " + v.numero() + ".");
        }
        return detalle(l.clave());
    }

    /**
     * Cambia el contrato completo. Los periodos y partidas con id se actualizan, los que no traen id se crean y los
     * que ya no vienen se dan de baja (si tienen pedidos, 409).
     */
    public Detalle actualizar(int id, ContratoCompleto d, String usuario) {
        Llave actual = propio(id);
        ContratoCompleto v = validar(d, id);
        boolean cambiaLlave = !actual.proveedor().equals(v.proveedorClave()) || !actual.numero().equals(v.numero());
        if (cambiaLlave && repo.pedidosDelContrato(actual) > 0) {
            throw new ConflictoException("El contrato ya tiene pedidos: no se le puede cambiar el número ni el proveedor.");
        }
        long u = usuarios.id(usuario);
        transaccion.executeWithoutResult(st -> {
            if (repo.actualizar(id, v.proveedorClave(), v.numero(), v.observaciones(), u) == 0) {
                throw new ConflictoException("El contrato ya no está vigente.");
            }
            Set<Long> vigentes = repo.periodosPropios(id);
            Set<Long> enviados = new HashSet<>();
            for (PeriodoCompleto p : v.periodos()) {
                if (p.id() != null) {
                    if (!vigentes.contains(p.id())) {
                        throw new ConflictoException("El periodo " + p.id() + " no es un periodo de este contrato.");
                    }
                    enviados.add(p.id());
                }
            }
            for (long periodo : vigentes) {
                if (!enviados.contains(periodo)) {
                    if (repo.pedidosDePeriodo(periodo) > 0) {
                        throw new ConflictoException("Un periodo que quitaste tiene pedidos: no se puede dar de baja.");
                    }
                    repo.darDeBajaPeriodo(periodo, u);
                }
            }
            for (PeriodoCompleto p : v.periodos()) guardarPeriodo(id, p, u);
        });
        return detalle(new Llave(actual.empresa(), v.proveedorClave(), v.numero()).clave());
    }

    public void darDeBaja(int id, String usuario) {
        Llave l = propio(id);
        if (repo.pedidosDelContrato(l) > 0) {
            throw new ConflictoException("El contrato tiene pedidos: no se puede dar de baja.");
        }
        repo.darDeBaja(id, usuarios.id(usuario));
    }

    private void guardarPeriodo(int contratoId, PeriodoCompleto p, long u) {
        long periodo;
        if (p.id() == null) {
            periodo = repo.crearPeriodo(contratoId, p, u);
        } else {
            periodo = p.id();
            if (repo.actualizarPeriodo(periodo, p, u) == 0) {
                throw new ConflictoException("El periodo " + periodo + " ya no está vigente.");
            }
        }
        Map<Long, String> vigentes = p.id() == null ? Map.of() : repo.partidasPropias(periodo);
        Set<Long> enviadas = new HashSet<>();
        for (PartidaCompleta pa : p.partidas()) if (pa.id() != null) enviadas.add(pa.id());
        for (Map.Entry<Long, String> partida : vigentes.entrySet()) {
            if (!enviadas.contains(partida.getKey())) {
                if (repo.pedidosDePartida(periodo, partida.getValue()) > 0) {
                    throw new ConflictoException("La medicina " + partida.getValue()
                            + " que quitaste tiene pedidos: no se puede dar de baja.");
                }
                repo.darDeBajaPartida(partida.getKey(), u);
            }
        }
        for (PartidaCompleta pa : p.partidas()) {
            if (pa.id() == null) {
                repo.crearPartida(periodo, pa, u);
                continue;
            }
            String anterior = vigentes.get(pa.id());
            if (anterior == null) {
                throw new ConflictoException("La partida " + pa.id() + " no es una medicina de este periodo.");
            }
            if (!anterior.equals(pa.clave()) && repo.pedidosDePartida(periodo, anterior) > 0) {
                throw new ConflictoException("La medicina " + anterior + " ya tiene pedidos: no se puede cambiar por otra.");
            }
            if (repo.actualizarPartida(pa.id(), pa, u) == 0) {
                throw new ConflictoException("La partida " + pa.id() + " ya no está vigente.");
            }
        }
    }

    // ------------------------------------------------------------------ Validación

    /** Valida todo el contrato antes de escribir nada y devuelve los datos ya normalizados. */
    private ContratoCompleto validar(ContratoCompleto d, int contratoId) {
        if (d == null) throw new SolicitudInvalidaException("Faltan los datos del contrato");
        String numero = texto(d.numero(), "número de contrato", 150, true);
        if (numero.contains("|")) throw new SolicitudInvalidaException("El número de contrato no puede llevar «|»");
        String proveedor = texto(d.proveedorClave(), "proveedor", 20, true);
        if (!repo.proveedorVigente(proveedor)) {
            throw new SolicitudInvalidaException("El proveedor no existe o está dado de baja");
        }
        if (repo.numeroEnUso(numero, contratoId)) {
            throw new ConflictoException("Ya existe un contrato con el número " + numero + " (del ERP o propio, "
                    + "aunque esté dado de baja). No se pueden duplicar contratos.");
        }
        List<PeriodoCompleto> entrada = d.periodos() == null ? List.of() : d.periodos();
        if (entrada.isEmpty()) throw new SolicitudInvalidaException("Captura al menos un periodo (ejercicio) del contrato");
        if (entrada.size() > 15) throw new SolicitudInvalidaException("Un contrato no puede llevar más de 15 periodos");
        List<PeriodoCompleto> periodos = new ArrayList<>();
        Set<String> vistos = new HashSet<>();
        for (PeriodoCompleto p : entrada) {
            if (p == null) throw new SolicitudInvalidaException("Hay un periodo vacío");
            PeriodoCompleto dp = validarPeriodo(p);
            if (!vistos.add(dp.tipo() + "/" + dp.ejercicio())) {
                throw new SolicitudInvalidaException("El ejercicio " + dp.ejercicio() + " está repetido con el mismo tipo ("
                        + dp.tipo() + "): un contrato no puede tener dos periodos iguales.");
            }
            List<PartidaCompleta> partidas = new ArrayList<>();
            Set<String> medicinas = new HashSet<>();
            for (PartidaCompleta pa : p.partidas() == null ? List.<PartidaCompleta>of() : p.partidas()) {
                if (pa == null) throw new SolicitudInvalidaException("Hay una medicina vacía en el ejercicio " + dp.ejercicio());
                PartidaCompleta v = validarPartida(pa);
                if (!medicinas.add(v.clave())) {
                    throw new SolicitudInvalidaException("Una medicina está repetida en el ejercicio " + dp.ejercicio());
                }
                partidas.add(v);
            }
            // Partidas y consumo solo muestran periodos PENDIENTE o CONCLUIDO con medicinas: uno así vacío no se vería
            if (partidas.isEmpty() && ("PENDIENTE".equals(dp.estatus()) || "CONCLUIDO".equals(dp.estatus()))) {
                throw new SolicitudInvalidaException("El ejercicio " + dp.ejercicio() + " está " + dp.estatus()
                        + " y necesita al menos una medicina (si aún no la tienes, déjalo en BORRADOR).");
            }
            periodos.add(new PeriodoCompleto(p.id(), dp.tipo(), dp.ejercicio(), dp.noProcedimiento(), dp.estatus(),
                    dp.fechaEmision(), dp.vigenteA(), partidas));
        }
        validarPlurianual(periodos);
        return new ContratoCompleto(proveedor, numero, texto(d.observaciones(), "observaciones", 500, false), periodos);
    }

    /** 404 si no existe o tiene baja. Los contratos del ERP no tienen id propio. */
    private Llave propio(int id) {
        return repo.propio(id).orElseThrow(() -> new RecursoNoEncontradoException(
                "No existe el contrato propio con id " + id + ". " + SOLO_LECTURA));
    }

    /** Un contrato plurianual tiene como máximo dos ejercicios consecutivos. */
    private static void validarPlurianual(List<PeriodoCompleto> periodos) {
        List<Integer> anios = periodos.stream().filter(p -> "PLURIANUAL".equals(p.tipo()))
                .map(PeriodoCompleto::ejercicio).sorted().toList();
        if (anios.isEmpty()) return;
        if (periodos.size() > 2) {
            throw new SolicitudInvalidaException("Un contrato plurianual solo puede tener dos ejercicios.");
        }
        if (anios.size() == 2 && anios.get(1) - anios.get(0) != 1) {
            throw new SolicitudInvalidaException("Los dos ejercicios de un contrato plurianual deben ser años consecutivos.");
        }
    }

    private static PeriodoCompleto validarPeriodo(PeriodoCompleto d) {
        String tipo = d.tipo() == null ? "" : d.tipo().trim().toUpperCase();
        if (!TIPOS.contains(tipo)) throw new SolicitudInvalidaException("'tipo' debe ser " + TIPOS);
        String estatus = d.estatus() == null ? "" : d.estatus().trim().toUpperCase();
        if (!ESTATUS.contains(estatus)) throw new SolicitudInvalidaException("'estatus' debe ser " + ESTATUS);
        if (d.ejercicio() == null || d.ejercicio() < 2000 || d.ejercicio() > 2100) {
            throw new SolicitudInvalidaException("'ejercicio' debe ser un año entre 2000 y 2100");
        }
        if (d.fechaEmision() != null && d.vigenteA() != null && d.vigenteA().isBefore(d.fechaEmision())) {
            throw new SolicitudInvalidaException("La vigencia no puede ser anterior a la fecha de emisión");
        }
        return new PeriodoCompleto(d.id(), tipo, d.ejercicio(), texto(d.noProcedimiento(), "número de procedimiento",
                50, false), estatus, d.fechaEmision(), d.vigenteA(), d.partidas());
    }

    private PartidaCompleta validarPartida(PartidaCompleta d) {
        String clave = d.clave() == null ? "" : d.clave().trim();
        if (clave.isEmpty() || !repo.medicamentoExiste(clave)) {
            throw new SolicitudInvalidaException("La medicina no existe en el catálogo");
        }
        if (d.minimo() == null || d.maximo() == null || d.minimo() < 0 || d.maximo() < 0) {
            throw new SolicitudInvalidaException("Mínimo y máximo son obligatorios y no pueden ser negativos");
        }
        if (d.minimo() > d.maximo()) throw new SolicitudInvalidaException("El mínimo no puede ser mayor que el máximo");
        if (d.costo() == null || d.costo().signum() < 0 || d.costo().compareTo(new BigDecimal("999999999999")) > 0) {
            throw new SolicitudInvalidaException("El costo unitario (sin IVA) es obligatorio y no puede ser negativo");
        }
        return new PartidaCompleta(d.id(), clave, texto(d.unidad(), "unidad", 50, false), d.minimo(), d.maximo(),
                d.costo());
    }

    private static Llave llave(String clave) {
        String[] partes = clave == null ? new String[0] : clave.split("\\|", 3);
        if (partes.length != 3 || partes[0].isBlank() || partes[1].isBlank() || partes[2].isBlank()) {
            throw new SolicitudInvalidaException("La clave del contrato no es válida.");
        }
        return new Llave(partes[0].trim(), partes[1].trim(), partes[2].trim());
    }

    /** Para el servicio de pedidos. */
    static Llave llaveDe(String clave) {
        return llave(clave);
    }
}
