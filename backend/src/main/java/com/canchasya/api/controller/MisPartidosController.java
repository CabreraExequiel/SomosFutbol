package com.canchasya.api.controller;

import com.canchasya.api.dto.PartidoPaginaResponse;
import com.canchasya.api.model.User;
import com.canchasya.api.service.MisPartidosService;

import lombok.RequiredArgsConstructor;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/partidos")
@RequiredArgsConstructor
public class MisPartidosController {

    private final MisPartidosService servicio;

    @GetMapping("/mis-partidos")
    public PartidoPaginaResponse listar(

        @AuthenticationPrincipal
        User usuario,

        @RequestParam(
            name = "pagina",
            defaultValue = "0"
        )
        int pagina,

        @RequestParam(
            name = "tamanio",
            defaultValue = "20"
        )
        int tamanio

    ) {

        return servicio.listar(
            usuario,
            pagina,
            tamanio
        );
    }
}
