package com.canchasya.api.controller;

import com.canchasya.api.dto.PartidoParticipanteGestionResponse;
import com.canchasya.api.model.User;
import com.canchasya.api.service.PartidoParticipanteDecisionService;

import lombok.RequiredArgsConstructor;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/partidos")
@RequiredArgsConstructor
public class PartidoParticipanteDecisionController {

    private final PartidoParticipanteDecisionService servicio;

    @PostMapping("/{id}/participantes/{participanteId}/rechazar")
    public PartidoParticipanteGestionResponse rechazar(

        @AuthenticationPrincipal
        User usuario,

        @PathVariable("id")
        Long partidoId,

        @PathVariable("participanteId")
        Long participanteId

    ) {

        return servicio.rechazar(

            usuario,

            partidoId,

            participanteId
        );
    }

    @PostMapping("/{id}/participantes/{participanteId}/aceptar")
    public PartidoParticipanteGestionResponse aceptar(

        @AuthenticationPrincipal
        User usuario,

        @PathVariable("id")
        Long partidoId,

        @PathVariable("participanteId")
        Long participanteId

    ) {

        return servicio.aceptar(

            usuario,

            partidoId,

            participanteId
        );
    }
}
