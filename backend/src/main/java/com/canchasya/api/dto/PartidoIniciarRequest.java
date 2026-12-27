package com.canchasya.api.dto;
import jakarta.validation.constraints.*;
public record PartidoIniciarRequest(@NotNull @PositiveOrZero Long version, @NotNull @AssertTrue Boolean confirmar) {}
