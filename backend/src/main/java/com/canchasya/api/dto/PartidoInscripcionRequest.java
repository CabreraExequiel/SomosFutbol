package com.canchasya.api.dto;

import com.canchasya.api.model.PosicionJugador;
import jakarta.validation.constraints.NotNull;

public record PartidoInscripcionRequest(@NotNull PosicionJugador posicionPreferida) {}
