package com.canchasya.api.model;

public enum ModalidadPartido {

    FUTBOL_5(5),
    FUTBOL_7(7),
    FUTBOL_8(8),
    FUTBOL_9(9),
    FUTBOL_11(11);

    private final int jugadoresPorEquipo;

    ModalidadPartido(int jugadoresPorEquipo) {
        this.jugadoresPorEquipo = jugadoresPorEquipo;
    }

    public int getJugadoresPorEquipo() {
        return jugadoresPorEquipo;
    }

    public int getCuposMaximos() {
        return jugadoresPorEquipo * 2;
    }
}
