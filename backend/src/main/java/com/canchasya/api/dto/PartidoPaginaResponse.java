package com.canchasya.api.dto;

import java.util.List;

public record PartidoPaginaResponse(

    List<PartidoListadoResponse> contenido,

    int pagina,
    int tamanio,

    long totalElementos,
    int totalPaginas,

    boolean primera,
    boolean ultima

) {

    public PartidoPaginaResponse {

        contenido = List.copyOf(contenido);
    }
}
