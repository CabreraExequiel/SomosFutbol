package com.canchasya.api.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Indicadores de solo lectura. Los cobros acreditados NO son equivalentes a reservas confirmadas. */
public record EstadisticasDuenoResponse(
        LocalDate desde,
        LocalDate hasta,
        long reservasTotales,
        long reservasConfirmadas,
        long reservasPendientes,
        long reservasCanceladas,
        BigDecimal montoReservasConfirmadas,
        BigDecimal cobrosAcreditados,
        BigDecimal horasConfirmadas,
        BigDecimal horasConfiguradas,
        BigDecimal ocupacionEstimadaPct,
        List<CanchaEstadistica> canchas
) {
    public record CanchaEstadistica(
            Long canchaId,
            String canchaNombre,
            long reservasTotales,
            long reservasConfirmadas,
            long reservasPendientes,
            long reservasCanceladas,
            BigDecimal montoReservasConfirmadas,
            BigDecimal cobrosAcreditados,
            BigDecimal horasConfirmadas,
            BigDecimal horasConfiguradas,
            BigDecimal ocupacionEstimadaPct
    ) {}
}
