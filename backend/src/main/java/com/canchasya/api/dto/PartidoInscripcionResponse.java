package com.canchasya.api.dto;

import com.canchasya.api.model.*;

public record PartidoInscripcionResponse(
    Long participanteId, Long partidoId, EstadoParticipante estado,
    PosicionJugador posicionPreferida, EstadoPartido estadoPartido,
    long jugadoresAceptados, long cuposDisponibles, Long version,
    boolean reinscripcion
) {}
