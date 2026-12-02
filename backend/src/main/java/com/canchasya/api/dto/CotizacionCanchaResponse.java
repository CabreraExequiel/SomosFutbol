package com.canchasya.api.dto;

import java.math.BigDecimal;

public record CotizacionCanchaResponse(
        Long canchaId, BigDecimal precioBase, BigDecimal precioFinal,
        int descuentoPct, String promocion
) {}
