package com.canchasya.api.controller;

import com.canchasya.api.dto.*;
import com.canchasya.api.model.User;
import com.canchasya.api.service.PartidoInscripcionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/partidos")
@RequiredArgsConstructor
public class PartidoInscripcionController {
    private final PartidoInscripcionService servicio;

    @PostMapping("/{id}/inscripcion")
    public ResponseEntity<PartidoInscripcionResponse> inscribir(
        @AuthenticationPrincipal User usuario, @PathVariable("id") Long partidoId,
        @Valid @RequestBody PartidoInscripcionRequest datos) {
        var respuesta = servicio.inscribir(usuario, partidoId, datos);
        return ResponseEntity.status(respuesta.reinscripcion() ? HttpStatus.OK : HttpStatus.CREATED)
            .body(respuesta);
    }
}
