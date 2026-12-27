package com.canchasya.api.controller;

import com.canchasya.api.dto.PartidoParticipantePaginaResponse;
import com.canchasya.api.model.EstadoParticipante;
import com.canchasya.api.model.User;
import com.canchasya.api.service.PartidoParticipanteGestionService;

import lombok.RequiredArgsConstructor;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/partidos")
@RequiredArgsConstructor
public class PartidoParticipanteGestionController {

    private final PartidoParticipanteGestionService servicio;

    @GetMapping("/{id}/participantes")
    public PartidoParticipantePaginaResponse listar(

        @AuthenticationPrincipal
        User usuario,

        @PathVariable("id")
        Long partidoId,

        @RequestParam(name = "estado", required = false)
        EstadoParticipante estado,

        @RequestParam(name = "pagina", defaultValue = "0")
        int pagina,

        @RequestParam(name = "tamanio", defaultValue = "20")
        int tamanio

    ) {

        return servicio.listar(

            usuario,

            partidoId,

            estado,

            pagina,

            tamanio
        );
    }
}
