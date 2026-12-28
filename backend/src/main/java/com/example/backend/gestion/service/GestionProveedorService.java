package com.example.backend.gestion.service;

import static com.example.backend.gestion.service.Textos.texto;

import java.util.List;

import org.springframework.stereotype.Service;

import com.example.backend.gestion.model.GestionProveedor.DatosProveedor;
import com.example.backend.gestion.model.GestionProveedor.ProveedorPropio;
import com.example.backend.gestion.repository.GestionProveedorRepository;
import com.example.backend.sanciones.excepcion.ConflictoException;
import com.example.backend.sanciones.excepcion.RecursoNoEncontradoException;
import com.example.backend.sanciones.excepcion.SolicitudInvalidaException;

/**
 * Proveedores capturados en la plataforma (SIGEPA, PR #32). Los de Intelisis no se editan: solo existen en
 * intelisis_proveedor, que escribe la sincronización.
 */
@Service
public class GestionProveedorService {

    private final GestionProveedorRepository repo;
    private final UsuarioSesion usuarios;

    public GestionProveedorService(GestionProveedorRepository repo, UsuarioSesion usuarios) {
        this.repo = repo;
        this.usuarios = usuarios;
    }

    public List<ProveedorPropio> listar(String busqueda) {
        return repo.listar(Textos.busqueda(busqueda));
    }

    public ProveedorPropio crear(DatosProveedor datos, String usuario) {
        DatosProveedor v = validar(datos, 0);
        return repo.buscar(repo.crear(v, usuarios.id(usuario))).orElseThrow();
    }

    public ProveedorPropio actualizar(int id, DatosProveedor datos, String usuario) {
        existente(id);
        DatosProveedor v = validar(datos, id);
        if (repo.actualizar(id, v, usuarios.id(usuario)) == 0) {
            throw new ConflictoException("El proveedor no se pudo modificar: ya no está vigente.");
        }
        return repo.buscar(id).orElseThrow();
    }

    /** Baja lógica. Con contratos o pedidos vigentes no se permite: primero hay que darlos de baja. */
    public void darDeBaja(int id, String usuario) {
        ProveedorPropio p = existente(id);
        if (p.contratos() > 0) {
            throw new ConflictoException("El proveedor tiene " + p.contratos()
                    + " contrato(s) vigente(s). Dalos de baja primero.");
        }
        long pedidos = repo.pedidos(p.clave());
        if (pedidos > 0) {
            throw new ConflictoException("El proveedor tiene " + pedidos + " pedido(s) vigente(s). Dalos de baja primero.");
        }
        repo.darDeBaja(id, usuarios.id(usuario));
    }

    private ProveedorPropio existente(int id) {
        return repo.buscar(id).orElseThrow(() -> new RecursoNoEncontradoException("No existe el proveedor con id " + id));
    }

    private DatosProveedor validar(DatosProveedor d, int id) {
        if (d == null) throw new SolicitudInvalidaException("Faltan los datos del proveedor");
        String nombre = texto(d.nombre(), "nombre", 150, true);
        String rfc = texto(d.rfc(), "RFC", 13, false);
        if (rfc != null) {
            rfc = rfc.toUpperCase();
            if (!rfc.matches("[A-ZÑ&]{3,4}\\d{6}[A-Z0-9]{3}")) {
                throw new SolicitudInvalidaException("El RFC no tiene un formato válido (12 o 13 caracteres)");
            }
            if (repo.rfcEnUso(rfc, id)) {
                throw new ConflictoException("Ya existe un proveedor propio con el RFC " + rfc);
            }
        }
        String correo = texto(d.correo(), "correo", 100, false);
        if (correo != null && !correo.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new SolicitudInvalidaException("El correo no es válido");
        }
        return new DatosProveedor(nombre, rfc, texto(d.contacto(), "contacto", 100, false), correo,
                texto(d.telefono(), "teléfono", 30, false), texto(d.domicilio(), "domicilio", 250, false),
                texto(d.notas(), "notas", 500, false));
    }
}
