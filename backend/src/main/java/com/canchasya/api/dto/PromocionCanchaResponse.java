package com.canchasya.api.dto;

import com.canchasya.api.model.PromocionCancha;
import java.time.LocalDate;
import java.time.LocalTime;

public record PromocionCanchaResponse(
        Long id, Long canchaId, String canchaNombre, String titulo, Integer descuentoPct,
        LocalDate fechaDesde, LocalDate fechaHasta, LocalTime horaInicio,
        LocalTime horaFin, boolean activa
) {
    public static PromocionCanchaResponse from(PromocionCancha p) {
        return new PromocionCanchaResponse(p.getId(), p.getCancha().getId(),
                p.getCancha().getNombre(), p.getTitulo(), p.getDescuentoPct(),
                p.getFechaDesde(), p.getFechaHasta(), p.getHoraInicio(), p.getHoraFin(), p.isActiva());
    }
}
