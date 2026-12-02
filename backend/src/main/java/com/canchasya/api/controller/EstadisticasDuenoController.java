package com.canchasya.api.controller;

import com.canchasya.api.dto.EstadisticasDuenoResponse;
import com.canchasya.api.model.User;
import com.canchasya.api.service.EstadisticasDuenoService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/dueno/estadisticas")
public class EstadisticasDuenoController {
    private final EstadisticasDuenoService estadisticasDuenoService;

    public EstadisticasDuenoController(EstadisticasDuenoService estadisticasDuenoService) {
        this.estadisticasDuenoService = estadisticasDuenoService;
    }

    @GetMapping
    @PreAuthorize("hasRole('DUENO')")
    public ResponseEntity<EstadisticasDuenoResponse> consultar(
            @AuthenticationPrincipal User usuario,
            @RequestParam(required = false) LocalDate desde,
            @RequestParam(required = false) LocalDate hasta,
            @RequestParam(required = false) Long canchaId) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(estadisticasDuenoService.consultar(usuario.getId(), desde, hasta, canchaId));
    }
}
