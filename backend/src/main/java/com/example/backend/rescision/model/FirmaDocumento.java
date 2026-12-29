package com.example.backend.rescision.model;

/** Quien firma un documento de la rescisión. cargo puede traer varios renglones (salto de línea). */
public record FirmaDocumento(String nombre, String cargo) {}
