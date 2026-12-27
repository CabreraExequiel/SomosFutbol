package com.canchasya.api.dto;

import com.canchasya.api.model.EstadoPartido;
import com.canchasya.api.model.TipoInscripcionPartido;

import java.util.List;

public record PartidoParticipantePaginaResponse(

    Long partidoId,

    Long version,

    EstadoPartido estadoPartido,

    TipoInscripcionPartido tipoInscripcion,

    int cuposTotales,

    long jugadoresAceptados,

    long solicitudesPendientes,

    long cuposDisponibles,

    List<PartidoParticipanteListadoResponse> contenido,

    int pagina,

    int tamanio,

    long totalElementos,

    int totalPaginas,

    boolean primera,

    boolean ultima

) {

    public PartidoParticipantePaginaResponse {

        contenido = List.copyOf(contenido);
    }
}
