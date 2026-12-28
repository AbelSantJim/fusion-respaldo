package com.example.backend.gestion.service;

import static com.example.backend.gestion.service.Textos.texto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.example.backend.gestion.model.GestionPedido.ContratoOpcion;
import com.example.backend.gestion.model.GestionPedido.Detalle;
import com.example.backend.gestion.model.GestionPedido.EnCurso;
import com.example.backend.gestion.model.GestionPedido.PartidaOpcion;
import com.example.backend.gestion.model.GestionPedido.PedidoCompleto;
import com.example.backend.gestion.model.GestionPedido.RenglonCompleto;
import com.example.backend.gestion.repository.GestionContratoRepository.Llave;
import com.example.backend.gestion.repository.GestionPedidoRepository;
import com.example.backend.sanciones.excepcion.ConflictoException;
import com.example.backend.sanciones.excepcion.RecursoNoEncontradoException;
import com.example.backend.sanciones.excepcion.SolicitudInvalidaException;

/**
 * Pedidos propios (SIGEPA, PR #32). Un pedido propio consume medicinas de las bolsas PENDIENTE o CONCLUIDO de un
 * contrato (de Intelisis o propio) sin pasar del máximo. Los pedidos de Intelisis se consultan pero no se editan.
 */
@Service
public class GestionPedidoService {

    /** Plazo de entrega de Farmacia: días naturales desde la emisión. */
    private static final int PLAZO_DIAS = 15;
    private static final Set<String> ESTATUS = Set.of("BORRADOR", "PENDIENTE", "CONCLUIDO", "CANCELADO");
    private static final String SOLO_LECTURA = "Este pedido viene del ERP (Intelisis) y es de solo lectura: "
            + "no se puede editar ni dar de baja desde la plataforma.";

    private final GestionPedidoRepository repo;
    private final TransactionTemplate transaccion;
    private final UsuarioSesion usuarios;

    public GestionPedidoService(GestionPedidoRepository repo, TransactionTemplate transaccion, UsuarioSesion usuarios) {
        this.repo = repo;
        this.transaccion = transaccion;
        this.usuarios = usuarios;
    }

    // ------------------------------------------------------------------ Consulta

    public Detalle detalle(long id) {
        return repo.detalle(id).orElseThrow(() -> noExiste(id));
    }

    public List<ContratoOpcion> contratos(String busqueda) {
        String b = busqueda == null ? "" : busqueda.trim();
        if (b.length() > 200) throw new SolicitudInvalidaException("El término de búsqueda no puede superar los 200 caracteres");
        return repo.contratos(b);
    }

    /** pedidoId: el pedido que se edita (su propio consumo no cuenta como "ya pedido"); 0 si es nuevo. */
    public List<PartidaOpcion> partidas(String contratoClave, long pedidoId) {
        return repo.partidas(GestionContratoService.llaveDe(contratoClave), pedidoId);
    }

    public List<EnCurso> enCurso(String contratoClave, long pedidoId) {
        return repo.enCurso(GestionContratoService.llaveDe(contratoClave), pedidoId);
    }

    // ------------------------------------------------------------------ Escritura

    public Detalle crear(PedidoCompleto d, String usuario) {
        Validado v = validar(d, 0);
        long u = usuarios.id(usuario);
        long id;
        try {
            id = transaccion.execute(st -> {
                long nuevo = repo.crear(v.llave(), v.datos(), v.importe(), u);
                for (RenglonCompleto r : v.datos().renglones()) {
                    repo.crearRenglon(nuevo, v.partidas().get(r.partidaId()), r, u);
                }
                return nuevo;
            });
        } catch (DuplicateKeyException ex) {
            throw new ConflictoException("Alguien más acaba de capturar un pedido con el folio " + v.datos().folio() + ".");
        }
        return detalle(id);
    }

    /** Renglones con id se actualizan, sin id se crean y los que ya no vienen se dan de baja. */
    public Detalle actualizar(long id, PedidoCompleto d, String usuario) {
        propio(id);
        Validado v = validar(d, id);
        long u = usuarios.id(usuario);
        transaccion.executeWithoutResult(st -> {
            if (repo.actualizar(id, v.llave(), v.datos(), v.importe(), u) == 0) {
                throw new ConflictoException("El pedido ya no está vigente.");
            }
            Set<Long> vigentes = repo.renglonesPropios(id);
            Set<Long> enviados = new HashSet<>();
            for (RenglonCompleto r : v.datos().renglones()) {
                if (r.id() == null) continue;
                if (!vigentes.contains(r.id())) {
                    throw new ConflictoException("El renglón " + r.id() + " no es un renglón de este pedido.");
                }
                enviados.add(r.id());
            }
            for (long renglon : vigentes) {
                if (!enviados.contains(renglon)) repo.darDeBajaRenglon(renglon, u);
            }
            for (RenglonCompleto r : v.datos().renglones()) {
                PartidaOpcion pa = v.partidas().get(r.partidaId());
                if (r.id() == null) repo.crearRenglon(id, pa, r, u);
                else if (repo.actualizarRenglon(r.id(), pa, r, u) == 0) {
                    throw new ConflictoException("El renglón " + r.id() + " ya no está vigente.");
                }
            }
        });
        return detalle(id);
    }

    /** Solo pedidos propios: los de Intelisis se cancelan allá y llegan con la sincronización. */
    public Detalle cancelar(long id, String usuario) {
        propio(id);
        if (repo.cancelar(id, usuarios.id(usuario)) == 0) throw new ConflictoException("El pedido ya está cancelado.");
        return detalle(id);
    }

    public void darDeBaja(long id, String usuario) {
        propio(id);
        if (repo.entradas(id) > 0) throw new ConflictoException("El pedido ya tiene entradas: no se puede dar de baja.");
        repo.darDeBaja(id, usuarios.id(usuario));
    }

    // ------------------------------------------------------------------ Validación

    private record Validado(PedidoCompleto datos, Llave llave, Map<String, PartidaOpcion> partidas, BigDecimal importe) {}

    private void propio(long id) {
        String origen = repo.origen(id).orElseThrow(() -> noExiste(id));
        if (!"SISTEMA".equals(origen)) throw new ConflictoException(SOLO_LECTURA);
    }

    /** Valida todo antes de escribir nada y devuelve los datos normalizados, el contrato y las partidas usadas. */
    private Validado validar(PedidoCompleto d, long pedidoId) {
        if (d == null) throw new SolicitudInvalidaException("Faltan los datos del pedido");
        if (d.contratoClave() == null || d.contratoClave().isBlank()) {
            throw new SolicitudInvalidaException("'contrato' es obligatorio");
        }
        Llave llave = GestionContratoService.llaveDe(d.contratoClave());
        String folio = texto(d.folio(), "folio", 20, true);
        if (repo.folioEnUso(folio, pedidoId)) {
            throw new ConflictoException("Ya existe un pedido con el folio " + folio + " (del ERP o propio, aunque esté "
                    + "dado de baja). No se pueden duplicar pedidos.");
        }
        String estatus = d.estatus() == null ? "" : d.estatus().trim().toUpperCase();
        if (!ESTATUS.contains(estatus)) throw new SolicitudInvalidaException("'estatus' debe ser " + ESTATUS);

        boolean vigente = estatus.equals("PENDIENTE") || estatus.equals("CONCLUIDO");
        // Un pedido a la vez por contrato: con uno propio en curso hay que cancelarlo (o concluirlo) antes de otro
        if (vigente) {
            List<EnCurso> enCurso = repo.enCurso(llave, pedidoId);
            if (!enCurso.isEmpty()) {
                throw new ConflictoException("El contrato ya tiene el pedido " + enCurso.get(0).folio() + " en curso "
                        + "(PENDIENTE). Cancélalo o conclúyelo antes de hacer otro pedido de este contrato.");
            }
        }
        // Emisión: hoy por omisión. Límite de entrega: emisión + 15 días naturales por omisión (se puede cambiar).
        LocalDate emision = d.fechaEmision() != null ? d.fechaEmision() : LocalDate.now();
        LocalDate entrega = d.fechaEntrega() != null ? d.fechaEntrega() : emision.plusDays(PLAZO_DIAS);
        antes(emision, entrega, "La fecha límite de entrega");
        antes(emision, d.fechaConclusion(), "La fecha de entrega real");
        // La fecha requerida se guarda como límite − 15 días: las sanciones cuentan su plazo desde requerida + 15
        LocalDate requerida = entrega.minusDays(PLAZO_DIAS);
        if (estatus.equals("CONCLUIDO") && d.fechaConclusion() == null) {
            throw new SolicitudInvalidaException("Un pedido CONCLUIDO necesita la fecha de entrega real");
        }
        LocalDate conclusion = estatus.equals("CONCLUIDO") ? d.fechaConclusion() : null;

        List<RenglonCompleto> entrada = d.renglones() == null ? List.of() : d.renglones();
        if (entrada.isEmpty()) throw new SolicitudInvalidaException("Agrega al menos una medicina al pedido");
        if (entrada.size() > 500) throw new SolicitudInvalidaException("Un pedido no puede llevar más de 500 medicinas");

        Map<String, PartidaOpcion> disponibles = new HashMap<>();
        for (PartidaOpcion pa : repo.partidas(llave, pedidoId)) disponibles.put(pa.id(), pa);
        if (disponibles.isEmpty()) {
            throw new SolicitudInvalidaException("El contrato no existe o no tiene ejercicios PENDIENTE o CONCLUIDO con medicinas");
        }
        // De un contrato plurianual el pedido sale de un solo ejercicio
        boolean plurianual = repo.esPlurianual(llave);
        Set<Integer> ejercicios = new HashSet<>();

        List<RenglonCompleto> renglones = new ArrayList<>();
        Map<String, PartidaOpcion> usadas = new HashMap<>();
        Set<String> medicinas = new HashSet<>();
        BigDecimal importe = BigDecimal.ZERO;
        boolean algunaMedicina = false;
        for (RenglonCompleto r : entrada) {
            if (r == null || r.partidaId() == null) throw new SolicitudInvalidaException("Hay una medicina sin partida del contrato");
            PartidaOpcion pa = disponibles.get(r.partidaId());
            if (pa == null) {
                throw new SolicitudInvalidaException("Una medicina no pertenece a un ejercicio PENDIENTE o CONCLUIDO del contrato elegido");
            }
            ejercicios.add(pa.ejercicio());
            if (plurianual && ejercicios.size() > 1) {
                throw new SolicitudInvalidaException("El contrato es plurianual: todas las medicinas del pedido deben ser "
                        + "de un mismo ejercicio.");
            }
            if (!medicinas.add(pa.clave())) {
                throw new SolicitudInvalidaException("La medicina " + pa.clave() + " está repetida: un pedido no repite medicina");
            }
            if (r.cantidad() == null || r.cantidad().signum() <= 0) {
                throw new SolicitudInvalidaException("La cantidad de " + pa.clave() + " debe ser mayor que cero");
            }
            if (r.cantidad().stripTrailingZeros().scale() > 0) {
                throw new SolicitudInvalidaException("La cantidad de " + pa.clave() + " debe ser un número entero");
            }
            // Un pedido cancelado o en borrador no consume el contrato; uno vigente no puede pasar del máximo
            if (vigente && pa.maximo() != null) {
                BigDecimal disponible = BigDecimal.valueOf(pa.maximo()).subtract(pa.pedido());
                if (r.cantidad().compareTo(disponible) > 0) {
                    throw new SolicitudInvalidaException("La cantidad de " + pa.clave() + " (" + r.cantidad().toPlainString()
                            + ") pasa lo disponible en el contrato (" + disponible.max(BigDecimal.ZERO).stripTrailingZeros().toPlainString()
                            + " de un máximo de " + pa.maximo() + ").");
                }
            }
            algunaMedicina |= "25301".equals(pa.partida());
            usadas.put(pa.id(), pa);
            if (pa.costo() != null) importe = importe.add(pa.costo().multiply(r.cantidad()));
            renglones.add(new RenglonCompleto(r.id(), pa.id(), r.cantidad(),
                    texto(r.ordenSuministro(), "orden de suministro", 50, false)));
        }
        if (!algunaMedicina) {
            throw new SolicitudInvalidaException("El pedido necesita al menos una medicina de la partida 25301 para aparecer en Pedidos");
        }
        PedidoCompleto datos = new PedidoCompleto(d.contratoClave(), folio,
                texto(d.noProcedimiento(), "número de procedimiento", 50, false), estatus, emision, requerida, entrega,
                conclusion, texto(d.proyecto(), "proyecto", 50, false),
                texto(d.tipoLicitacion(), "tipo de licitación", 50, false), renglones);
        return new Validado(datos, llave, usadas, importe);
    }

    private static void antes(LocalDate emision, LocalDate otra, String campo) {
        if (otra != null && otra.isBefore(emision)) {
            throw new SolicitudInvalidaException(campo + " no puede ser anterior a la fecha de emisión");
        }
    }

    private static RecursoNoEncontradoException noExiste(long id) {
        return new RecursoNoEncontradoException("No existe el pedido con id " + id);
    }
}
