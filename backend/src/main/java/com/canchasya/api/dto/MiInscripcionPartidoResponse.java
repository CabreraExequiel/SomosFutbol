package com.canchasya.api.dto;

import com.canchasya.api.model.*;

public record MiInscripcionPartidoResponse(
    Long partidoId, Long usuarioId, Long participanteId,
    EstadoParticipante estado, PosicionJugador posicionPreferida,
    boolean organizador, EstadoPartido estadoPartido,
    TipoInscripcionPartido tipoInscripcion, int cuposTotales,
    long jugadoresAceptados, long cuposDisponibles, Long version,
    boolean puedeInscribirse, boolean puedeRetirarse
) {}
