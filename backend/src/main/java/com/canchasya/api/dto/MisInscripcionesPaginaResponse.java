package com.canchasya.api.dto;

import com.canchasya.api.model.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** Resumen privado. Las acciones se consultan en /{id}/mi-inscripcion. */
public record MisInscripcionesPaginaResponse(
        List<Inscripcion> contenido, int pagina, int tamanio, long totalElementos,
        int totalPaginas, boolean primera, boolean ultima) {

    public MisInscripcionesPaginaResponse {
        contenido = List.copyOf(contenido);
    }

    public record Inscripcion(
            Long partidoId, String titulo, ModalidadPartido modalidad, LocalDate fecha,
            LocalTime horaInicio, LocalTime horaFin, String ciudad, String provincia,
            String ubicacion, BigDecimal precioPorJugador,
            EstadoPartido estadoPartido, TipoInscripcionPartido tipoInscripcion,
            EstadoParticipante estado, PosicionJugador posicionPreferida,
            int cuposTotales, long jugadoresAceptados, long cuposDisponibles,
            boolean activa, Long version) {}
}
