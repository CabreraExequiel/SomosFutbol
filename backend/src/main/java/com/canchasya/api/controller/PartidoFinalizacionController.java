package com.canchasya.api.controller;
import com.canchasya.api.dto.*;
import com.canchasya.api.model.User;
import com.canchasya.api.service.PartidoFinalizacionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/partidos")
@RequiredArgsConstructor
public class PartidoFinalizacionController {
    private final PartidoFinalizacionService servicio;
    @PostMapping("/{id}/finalizar")
    public PartidoAdministracionResponse finalizar(@AuthenticationPrincipal User usuario,
        @PathVariable("id") Long id, @Valid @RequestBody PartidoFinalizarRequest datos) {
        return servicio.finalizar(usuario, id, datos);
    }
}
