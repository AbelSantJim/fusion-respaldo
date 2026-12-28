package com.example.backend.notificaciones.service;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import com.example.backend.sanciones.excepcion.ConflictoException;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

/**
 * Envío de correos HTML. El servidor SMTP sale de variables de entorno (SPRING_MAIL_HOST, SPRING_MAIL_PORT,
 * SPRING_MAIL_USERNAME, SPRING_MAIL_PASSWORD) y el remitente de NOTIFICACIONES_REMITENTE; nada de eso va en el
 * repositorio. Sin SPRING_MAIL_HOST, Spring no crea el JavaMailSender y cualquier envío responde 409.
 */
@Service
public class CorreoService {

    static final String SIN_SERVIDOR = "No hay servidor de correo configurado (variables SPRING_MAIL_HOST y "
            + "NOTIFICACIONES_REMITENTE del servidor).";

    private final ObjectProvider<JavaMailSender> enviador;
    private final String remitente;

    public CorreoService(ObjectProvider<JavaMailSender> enviador,
                         @Value("${notificaciones.remitente:}") String remitente) {
        this.enviador = enviador;
        this.remitente = remitente == null ? "" : remitente.trim();
    }

    public boolean configurado() {
        return enviador.getIfAvailable() != null && !remitente.isBlank();
    }

    /** Envía un correo. Lanza una excepción si el servidor lo rechaza o no responde. */
    public void enviar(String para, String asunto, String html) {
        JavaMailSender mail = enviador.getIfAvailable();
        if (mail == null || remitente.isBlank()) {
            throw new ConflictoException(SIN_SERVIDOR);
        }
        try {
            MimeMessage mensaje = mail.createMimeMessage();
            MimeMessageHelper ayudante = new MimeMessageHelper(mensaje, false, "UTF-8");
            ayudante.setFrom(remitente);
            ayudante.setTo(para);
            ayudante.setSubject(asunto);
            ayudante.setText(html, true);
            mail.send(mensaje);
        } catch (MessagingException ex) {
            throw new IllegalStateException("No se pudo armar el correo: " + ex.getMessage(), ex);
        }
    }
}
