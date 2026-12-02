package com.canchasya.api.controller;

import com.canchasya.api.dto.*;
import com.canchasya.api.model.User;
import com.canchasya.api.service.PromocionCanchaService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.http.CacheControl;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@RestController
@RequiredArgsConstructor
public class PromocionCanchaController {
    private final PromocionCanchaService servicio;

    @GetMapping("/api/dueno/promociones")
    public ResponseEntity<List<PromocionCanchaResponse>> listar(@AuthenticationPrincipal User usuario) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(servicio.listar(usuario));
    }

    @PostMapping("/api/dueno/promociones")
    public ResponseEntity<PromocionCanchaResponse> crear(
            @Valid @RequestBody PromocionCanchaRequest pedido, @AuthenticationPrincipal User usuario) {
        return ResponseEntity.ok(servicio.crear(pedido, usuario));
    }

    @PatchMapping("/api/dueno/promociones/{id}/desactivar")
    public ResponseEntity<PromocionCanchaResponse> desactivar(
            @PathVariable Long id, @AuthenticationPrincipal User usuario) {
        return ResponseEntity.ok(servicio.desactivar(id, usuario));
    }

    @GetMapping("/api/canchas/{id}/cotizacion")
    public ResponseEntity<CotizacionCanchaResponse> cotizar(@PathVariable Long id,
            @RequestParam LocalDate fecha, @RequestParam LocalTime horaInicio,
            @RequestParam LocalTime horaFin) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(servicio.cotizar(id, fecha, horaInicio, horaFin));
    }
}
