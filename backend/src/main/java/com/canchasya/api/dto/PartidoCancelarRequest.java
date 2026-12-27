package com.canchasya.api.dto;

import jakarta.validation.constraints.*;

public record PartidoCancelarRequest(

    @NotNull
    @PositiveOrZero
    Long version,

    @NotNull
    @AssertTrue
    Boolean confirmar,

    @Size(max = 500)
    String motivo

) {}
