package com.canchasya.api.controller;

import com.canchasya.api.dto.MiInscripcionPartidoResponse;
import com.canchasya.api.model.User;
import com.canchasya.api.service.MiInscripcionPartidoService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/partidos")
@RequiredArgsConstructor
public class MiInscripcionPartidoController {
    private final MiInscripcionPartidoService servicio;

    @GetMapping("/{id}/mi-inscripcion")
    public ResponseEntity<MiInscripcionPartidoResponse> consultar(
        @AuthenticationPrincipal User usuario, @PathVariable("id") Long partidoId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(servicio.consultar(usuario, partidoId));
    }
}
