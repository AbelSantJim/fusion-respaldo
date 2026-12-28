package com.example.backend.seguimiento.model;

import java.util.List;

/** Una página de resultados más los datos que el frontend necesita para paginar. */
public record Pagina<T>(
        List<T> contenido,
        int pagina,
        int tamanio,
        long totalElementos,
        int totalPaginas
) {
    public static <T> Pagina<T> de(List<T> contenido, int pagina, int tamanio, long totalElementos) {
        int totalPaginas = (int) Math.ceil((double) totalElementos / tamanio);
        return new Pagina<>(contenido, pagina, tamanio, totalElementos, totalPaginas);
    }
}
