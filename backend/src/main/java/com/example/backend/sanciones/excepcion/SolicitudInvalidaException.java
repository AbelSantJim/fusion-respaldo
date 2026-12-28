package com.example.backend.sanciones.excepcion;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Solicitud con datos inválidos (400). Viene de SIGEPA; GlobalExceptionHandler la responde como {mensaje}. */
public class SolicitudInvalidaException extends ResponseStatusException {
    public SolicitudInvalidaException(String mensaje) {
        super(HttpStatus.BAD_REQUEST, mensaje);
    }
}
