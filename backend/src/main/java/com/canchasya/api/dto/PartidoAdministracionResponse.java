package com.canchasya.api.dto;

public record PartidoAdministracionResponse(

    PartidoListadoResponse partido,

    Long version,

    boolean puedeEditar,

    boolean puedeCancelar,

    String motivoNoEditable

) {}
