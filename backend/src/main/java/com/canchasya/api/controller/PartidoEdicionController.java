package com.canchasya.api.controller;

import com.canchasya.api.dto.PartidoAdministracionResponse;
import com.canchasya.api.dto.PartidoEditarRequest;
import com.canchasya.api.model.User;
import com.canchasya.api.service.PartidoEdicionService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/partidos")
@RequiredArgsConstructor
public class PartidoEdicionController {

    private final PartidoEdicionService servicio;

    @GetMapping("/{id}/administracion")
    public PartidoAdministracionResponse consultar(

        @AuthenticationPrincipal
        User usuario,

        @PathVariable("id")
        Long partidoId

    ) {

        return servicio.consultar(
            usuario,
            partidoId
        );
    }

    @PutMapping("/{id}")
    public PartidoAdministracionResponse editar(

        @AuthenticationPrincipal
        User usuario,

        @PathVariable("id")
        Long partidoId,

        @Valid
        @RequestBody
        PartidoEditarRequest datos

    ) {

        return servicio.editar(

            usuario,

            partidoId,

            datos
        );
    }
}
