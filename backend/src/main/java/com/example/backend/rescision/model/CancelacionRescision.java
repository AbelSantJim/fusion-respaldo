package com.example.backend.rescision.model;

/** Cancelar una rescisión en proceso: quién y por qué (obligatorios). */
public record CancelacionRescision(String nombre, String oficina, String motivo) {}
