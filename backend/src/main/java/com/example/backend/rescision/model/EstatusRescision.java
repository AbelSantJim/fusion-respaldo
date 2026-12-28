package com.example.backend.rescision.model;

/** EN_PROCESO: el trámite sigue; RESCINDIDO: llegó al último paso; CANCELADA: Farmacia la detuvo (queda el historial). */
public enum EstatusRescision {
    EN_PROCESO,
    RESCINDIDO,
    CANCELADA
}
