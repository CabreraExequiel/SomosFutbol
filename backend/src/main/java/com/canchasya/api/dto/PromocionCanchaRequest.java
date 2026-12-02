package com.canchasya.api.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.time.LocalTime;

public record PromocionCanchaRequest(
        @NotNull Long canchaId,
        @NotBlank @Size(max = 80) String titulo,
        @NotNull @Min(5) @Max(50) Integer descuentoPct,
        @NotNull LocalDate fechaDesde,
        @NotNull LocalDate fechaHasta,
        @NotNull LocalTime horaInicio,
        @NotNull LocalTime horaFin
) {}
