package com.canchasya.api.controller;

import com.canchasya.api.dto.PartidoPaginaResponse;

import com.canchasya.api.model.ModalidadPartido;
import com.canchasya.api.model.User;

import com.canchasya.api.service.PartidoListadoService;

import lombok.RequiredArgsConstructor;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/partidos")
@RequiredArgsConstructor
public class PartidoController {

    private final PartidoListadoService listadoService;

    @GetMapping
    public PartidoPaginaResponse listar(

        @AuthenticationPrincipal
        User usuario,

        @RequestParam(
            name = "ciudadId",
            required = false
        )
        Long ciudadId,

        @RequestParam(
            name = "modalidad",
            required = false
        )
        ModalidadPartido modalidad,

        @RequestParam(
            name = "fechaDesde",
            required = false
        )
        @DateTimeFormat(
            iso = DateTimeFormat.ISO.DATE
        )
        LocalDate fechaDesde,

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

        return listadoService.listar(

            usuario,
            ciudadId,
            modalidad,
            fechaDesde,
            pagina,
            tamanio
        );
    }
}
