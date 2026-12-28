package com.example.backend.sanciones.excepcion;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** La operación choca con el estado actual de los datos (409). Viene de SIGEPA; GlobalExceptionHandler la responde como {mensaje}. */
public class ConflictoException extends ResponseStatusException {
    public ConflictoException(String mensaje) {
        super(HttpStatus.CONFLICT, mensaje);
    }
}
