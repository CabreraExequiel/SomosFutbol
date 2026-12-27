package com.canchasya.api.dto;
import jakarta.validation.constraints.*;
public record PartidoFinalizarRequest(@NotNull @PositiveOrZero Long version, @NotNull @AssertTrue Boolean confirmar) {}
