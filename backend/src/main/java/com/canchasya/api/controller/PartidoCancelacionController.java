package com.canchasya.api.controller;

import com.canchasya.api.dto.PartidoAdministracionResponse;
import com.canchasya.api.dto.PartidoCancelarRequest;
import com.canchasya.api.model.User;
import com.canchasya.api.service.PartidoCancelacionService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/partidos")
@RequiredArgsConstructor
public class PartidoCancelacionController {

    private final PartidoCancelacionService servicio;

    @PostMapping("/{id}/cancelar")
    public PartidoAdministracionResponse cancelar(

        @AuthenticationPrincipal
        User usuario,

        @PathVariable("id")
        Long partidoId,

        @Valid
        @RequestBody
        PartidoCancelarRequest datos

    ) {

        return servicio.cancelar(

            usuario,

            partidoId,

            datos
        );
    }
}
