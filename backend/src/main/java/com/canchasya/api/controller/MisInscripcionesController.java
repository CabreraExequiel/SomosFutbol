package com.canchasya.api.controller;

import com.canchasya.api.dto.MisInscripcionesPaginaResponse;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.EstadoParticipante;
import com.canchasya.api.model.User;
import com.canchasya.api.service.MisInscripcionesService;
import com.canchasya.api.service.MisInscripcionesService.Vista;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/partidos")
public class MisInscripcionesController {
    private static final Set<String> PERMITIDOS = Set.of("vista", "estado", "pagina", "tamanio");
    private final MisInscripcionesService servicio;

    public MisInscripcionesController(MisInscripcionesService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/mis-inscripciones")
    public ResponseEntity<MisInscripcionesPaginaResponse> listar(
            @AuthenticationPrincipal User usuario, @RequestParam MultiValueMap<String, String> filtros) {
        if (usuario == null || usuario.getId() == null || usuario.getId() <= 0)
            throw new ApiException("Necesitas iniciar sesion.", HttpStatus.UNAUTHORIZED);
        for (var entrada : filtros.entrySet()) {
            if (!PERMITIDOS.contains(entrada.getKey()) || entrada.getValue().size() != 1
                    || entrada.getValue().getFirst() == null || entrada.getValue().getFirst().isBlank())
                throw invalido();
        }
        Vista vista;
        EstadoParticipante estado;
        int pagina, tamanio;
        try {
            vista = filtros.containsKey("vista")
                    ? Vista.valueOf(filtros.getFirst("vista").toUpperCase(Locale.ROOT)) : Vista.TODAS;
            estado = filtros.containsKey("estado")
                    ? EstadoParticipante.valueOf(filtros.getFirst("estado").toUpperCase(Locale.ROOT)) : null;
            pagina = filtros.containsKey("pagina") ? Integer.parseInt(filtros.getFirst("pagina")) : 0;
            tamanio = filtros.containsKey("tamanio") ? Integer.parseInt(filtros.getFirst("tamanio")) : 20;
        } catch (IllegalArgumentException ex) {
            throw invalido();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(servicio.listar(usuario, vista, estado, pagina, tamanio));
    }

    private ApiException invalido() {
        return new ApiException("Filtros de inscripciones invalidos.", HttpStatus.BAD_REQUEST);
    }
}
