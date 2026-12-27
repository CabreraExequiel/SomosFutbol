package com.canchasya.api.controller;

import com.canchasya.api.dto.PartidoParticipanteGestionResponse;
import com.canchasya.api.model.User;
import com.canchasya.api.service.PartidoParticipanteRetiroService;
import com.canchasya.api.service.PartidoParticipanteExpulsionService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/partidos")
@RequiredArgsConstructor
public class PartidoParticipanteSalidaController {
    private final PartidoParticipanteRetiroService retiro;
    private final PartidoParticipanteExpulsionService expulsion;

    @PostMapping("/{id}/inscripcion/retirar")
    public PartidoParticipanteGestionResponse retirar(
        @AuthenticationPrincipal User usuario,
        @PathVariable("id") Long partidoId) {
        return retiro.retirar(usuario, partidoId);
    }

    @PostMapping("/{id}/participantes/{participanteId}/expulsar")
    public PartidoParticipanteGestionResponse expulsar(
        @AuthenticationPrincipal User usuario,
        @PathVariable("id") Long partidoId,
        @PathVariable("participanteId") Long participanteId) {
        return expulsion.expulsar(usuario, partidoId, participanteId);
    }
}
