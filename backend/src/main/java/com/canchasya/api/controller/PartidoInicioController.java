package com.canchasya.api.controller;
import com.canchasya.api.dto.*;
import com.canchasya.api.model.User;
import com.canchasya.api.service.PartidoInicioService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/partidos")
@RequiredArgsConstructor
public class PartidoInicioController {
    private final PartidoInicioService servicio;
    @PostMapping("/{id}/iniciar")
    public PartidoAdministracionResponse iniciar(@AuthenticationPrincipal User usuario,
        @PathVariable("id") Long id, @Valid @RequestBody PartidoIniciarRequest datos) {
        return servicio.iniciar(usuario, id, datos);
    }
}
