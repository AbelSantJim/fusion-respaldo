package com.example.backend.sanciones.excepcion;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** No existe lo que se pidió (404). Viene de SIGEPA; GlobalExceptionHandler la responde como {mensaje}. */
public class RecursoNoEncontradoException extends ResponseStatusException {
    public RecursoNoEncontradoException(String mensaje) {
        super(HttpStatus.NOT_FOUND, mensaje);
    }
}
