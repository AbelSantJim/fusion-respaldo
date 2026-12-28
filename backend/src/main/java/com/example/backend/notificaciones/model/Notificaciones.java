package com.example.backend.notificaciones.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Records de la pantalla Correos. */
public final class Notificaciones {

    private Notificaciones() {}

    /** Un usuario de SICOMED que puede recibir correos (usuario.activo = 1). */
    public record Destinatario(long id, String nombre, String nombreUsuario, String correo, String rol) {}

    /** Fila del panel: el usuario y los correos que recibe. */
    public record UsuarioNotificaciones(long id, String nombre, String nombreUsuario, String correo, String rol,
                                        List<CategoriaNotificacion> categorias) {}

    /** Una categoría para el panel. */
    public record Categoria(String codigo, String etiqueta, String descripcion) {}

    /**
     * @param correoConfigurado hay servidor SMTP (spring.mail.host) y remitente
     * @param programados       notificaciones.habilitada: los envíos programados están activos
     */
    public record Configuracion(List<Categoria> categorias, boolean correoConfigurado, boolean programados,
                                int umbralConsumo, int faltasAviso) {}

    /**
     * Resultado de una corrida de envío.
     *
     * @param elementos órdenes, oficios o contratos incluidos en el correo
     * @param omitidos  suscritos que ya lo tenían en ese periodo, sin correo o dados de baja en SICOMED
     * @param mensaje   explicación cuando no se envió nada
     */
    public record ResultadoEnvio(int elementos, int enviados, int errores, int omitidos, String mensaje) {}

    /** Un renglón de la bitácora (notificacion_envio). tipo: DIARIO, SEMANAL o PRUEBA; estado: ENVIADO o ERROR. */
    public record EnvioNotificacion(long id, String categoria, String tipo, long usuarioId, String usuario,
                                    String correo, LocalDate fechaResumen, int elementos, String estado, String error,
                                    String solicitadoPor, LocalDateTime enviadoEn) {}
}
