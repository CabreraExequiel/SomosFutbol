package com.canchasya.api.dto;

import com.canchasya.api.model.EstadoPartido;
import com.canchasya.api.model.ModalidadPartido;
import com.canchasya.api.model.TipoInscripcionPartido;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

public record PartidoListadoResponse(

    Long id,
    String titulo,
    String descripcion,

    ModalidadPartido modalidad,
    EstadoPartido estado,
    TipoInscripcionPartido tipoInscripcion,

    LocalDate fecha,
    LocalTime horaInicio,
    LocalTime horaFin,

    Long ciudadId,
    String ciudad,
    String provincia,
    String ubicacion,

    Long organizadorId,
    String organizadorNombre,

    int cuposTotales,
    long jugadoresAceptados,
    long cuposDisponibles,

    BigDecimal precioPorJugador,

    boolean vinculadoAReserva

) {}
