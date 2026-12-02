package com.canchasya.api.controller;

import com.canchasya.api.model.User;
import com.canchasya.api.service.ReportesDuenoService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/dueno/reportes")
@PreAuthorize("hasRole('DUENO')")
public class ReportesDuenoController {
    private static final MediaType CSV = MediaType.parseMediaType("text/csv; charset=UTF-8");
    private final ReportesDuenoService reportes;

    public ReportesDuenoController(ReportesDuenoService reportes) {
        this.reportes = reportes;
    }

    @GetMapping("/reservas.csv")
    public ResponseEntity<byte[]> reservas(@AuthenticationPrincipal User usuario,
            @RequestParam(required = false) LocalDate desde,
            @RequestParam(required = false) LocalDate hasta,
            @RequestParam(required = false) Long canchaId) {
        return descargar("reservas", reportes.reservasCsv(usuario.getId(), desde, hasta, canchaId));
    }

    @GetMapping("/economico.csv")
    public ResponseEntity<byte[]> economico(@AuthenticationPrincipal User usuario,
            @RequestParam(required = false) LocalDate desde,
            @RequestParam(required = false) LocalDate hasta,
            @RequestParam(required = false) Long canchaId) {
        return descargar("economico", reportes.economicoCsv(usuario.getId(), desde, hasta, canchaId));
    }

    @GetMapping("/ocupacion.csv")
    public ResponseEntity<byte[]> ocupacion(@AuthenticationPrincipal User usuario,
            @RequestParam(required = false) LocalDate desde,
            @RequestParam(required = false) LocalDate hasta,
            @RequestParam(required = false) Long canchaId) {
        return descargar("ocupacion", reportes.ocupacionCsv(usuario.getId(), desde, hasta, canchaId));
    }

    private static ResponseEntity<byte[]> descargar(String tipo, byte[] contenido) {
        // El nombre del archivo usa solo nombres estaticos, nunca datos suministrados por el usuario.
        String nombre = "somos-futbol-" + tipo + ".csv";
        return ResponseEntity.ok()
                .contentType(CSV)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + nombre + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .body(contenido);
    }
}
