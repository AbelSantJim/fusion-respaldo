package com.example.backend.seguimiento.model;

/**
 * Una línea de la bandeja "¿Qué sigue?": cuántos expedientes esperan en una etapa abierta y cuánto lleva el más antiguo
 * sin avanzar.
 *
 * @param diasMasAntiguo días desde el último avance del expediente que más espera (0 si no hay ninguno)
 */
public record PendienteEtapa(EtapaSancion etapa, int cantidad, int diasMasAntiguo) {}
