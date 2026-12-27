package com.canchasya.api.dto;

import com.canchasya.api.model.EstadoParticipante;
import com.canchasya.api.model.PosicionJugador;

import java.time.LocalDateTime;

public record PartidoParticipanteListadoResponse(

    Long participanteId,

    Long usuarioId,

    String nombre,

    EstadoParticipante estado,

    PosicionJugador posicionPreferida,

    boolean organizador,

    LocalDateTime createdAt,

    LocalDateTime updatedAt

) {}
