package com.canchasya.api.dto;

import com.canchasya.api.model.EstadoPartido;
import com.canchasya.api.model.EstadoParticipante;
import com.canchasya.api.model.PosicionJugador;

public record PartidoParticipanteGestionResponse(

    Long partidoId,

    Long participanteId,

    Long usuarioId,

    EstadoParticipante estado,

    PosicionJugador posicionPreferida,

    EstadoPartido estadoPartido,

    int cuposTotales,

    long jugadoresAceptados,

    long solicitudesPendientes,

    long cuposDisponibles,

    Long version

) {}
