package com.canchasya.api.controller;

import com.canchasya.api.dto.PartidoCrearRequest;
import com.canchasya.api.dto.PartidoListadoResponse;
import com.canchasya.api.model.User;
import com.canchasya.api.service.PartidoCreacionService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/partidos")
@RequiredArgsConstructor
public class PartidoCreacionController {

    private final PartidoCreacionService servicio;

    @PostMapping
    public ResponseEntity<PartidoListadoResponse> crear(

        @AuthenticationPrincipal
        User usuario,

        @Valid
        @RequestBody
        PartidoCrearRequest datos

    ) {

        PartidoListadoResponse resultado =
            servicio.crear(
                usuario,
                datos
            );

        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(resultado);
    }
}
