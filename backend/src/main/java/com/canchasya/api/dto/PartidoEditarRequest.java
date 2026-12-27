package com.canchasya.api.dto;

import com.canchasya.api.model.ModalidadPartido;
import com.canchasya.api.model.TipoInscripcionPartido;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

public record PartidoEditarRequest(

    @NotNull
    @PositiveOrZero
    Long version,

    @NotBlank
    @Size(max = 120)
    String titulo,

    @Size(max = 2000)
    String descripcion,

    @NotNull
    ModalidadPartido modalidad,

    @NotNull
    @Positive
    Long ciudadId,

    @NotBlank
    @Size(max = 255)
    String ubicacion,

    @NotNull
    LocalDate fecha,

    @NotNull
    LocalTime horaInicio,

    @NotNull
    LocalTime horaFin,

    @NotNull
    @Min(2)
    @Max(22)
    Integer cuposTotales,

    @DecimalMin("0.00")
    @Digits(integer = 10, fraction = 2)
    BigDecimal precioPorJugador,

    @NotNull
    TipoInscripcionPartido tipoInscripcion

) {}
