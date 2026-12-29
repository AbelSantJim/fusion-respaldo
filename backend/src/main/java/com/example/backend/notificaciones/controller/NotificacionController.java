package com.example.backend.notificaciones.controller;

import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.backend.notificaciones.model.CategoriaNotificacion;
import com.example.backend.notificaciones.model.Notificaciones.Configuracion;
import com.example.backend.notificaciones.model.Notificaciones.EnvioNotificacion;
import com.example.backend.notificaciones.model.Notificaciones.ResultadoEnvio;
import com.example.backend.notificaciones.model.Notificaciones.UsuarioNotificaciones;
import com.example.backend.notificaciones.service.NotificacionService;
import com.example.backend.seguimiento.model.Pagina;

/**
 * Pantalla Correos (Administración, 28/12/2026; antes en Supervisión): qué correos recibe cada usuario, envíos a demanda,
 * vista previa y bitácora. Va bajo /api/usuarios, que SecurityConfig ya deja solo al rol ADMIN.
 */
@RestController
@RequestMapping("/api/usuarios/notificaciones")
public class NotificacionController {

    private final NotificacionService servicio;

    public NotificacionController(NotificacionService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/configuracion")
    public Configuracion configuracion() {
        return servicio.configuracion();
    }

    /** Usuarios activos de SICOMED con los correos que reciben. */
    @GetMapping("/usuarios")
    public List<UsuarioNotificaciones> usuarios() {
        return servicio.usuarios();
    }

    /** Reemplaza los correos del usuario por los enviados (lista vacía = no recibe nada). */
    @PutMapping("/usuarios/{usuarioId}/categorias")
    public UsuarioNotificaciones asignar(@PathVariable long usuarioId, @RequestBody List<String> categorias,
                                         Authentication auth) {
        return servicio.asignar(usuarioId, categorias, auth.getName());
    }

    // {categoria}: sanciones, consumo-contratos o rescision-contratos.

    /** El correo tal como saldría hoy, para abrirlo en el navegador. No envía nada. */
    @GetMapping(value = "/{categoria}/vista-previa", produces = MediaType.TEXT_HTML_VALUE + ";charset=UTF-8")
    public String vistaPrevia(@PathVariable String categoria) {
        return servicio.vistaPrevia(CategoriaNotificacion.desdeParametro(categoria));
    }

    /** Envía ahora el correo a un usuario (queda como PRUEBA; no cuenta para el programado). */
    @PostMapping("/{categoria}/prueba")
    public ResultadoEnvio prueba(@PathVariable String categoria, @RequestParam long usuarioId, Authentication auth) {
        return servicio.enviarPrueba(CategoriaNotificacion.desdeParametro(categoria), usuarioId, auth.getName());
    }

    /** Corre ahora el envío programado para los suscritos que aún no lo reciben en ese día o semana. */
    @PostMapping("/{categoria}/programado")
    public ResultadoEnvio programado(@PathVariable String categoria, Authentication auth) {
        return servicio.enviarProgramado(CategoriaNotificacion.desdeParametro(categoria), auth.getName());
    }

    /** Envía ahora el correo a todos los suscritos, aunque ya lo hayan recibido (queda como PRUEBA). */
    @PostMapping("/{categoria}/todos")
    public ResultadoEnvio todos(@PathVariable String categoria, Authentication auth) {
        return servicio.enviarATodosAhora(CategoriaNotificacion.desdeParametro(categoria), auth.getName());
    }

    /** Bitácora de envíos, paginada (páginas desde 0), del más reciente al más antiguo. */
    @GetMapping("/envios")
    public Pagina<EnvioNotificacion> envios(@RequestParam(defaultValue = "0") int pagina,
                                            @RequestParam(defaultValue = "10") int tamanio) {
        return servicio.envios(pagina, tamanio);
    }
}
