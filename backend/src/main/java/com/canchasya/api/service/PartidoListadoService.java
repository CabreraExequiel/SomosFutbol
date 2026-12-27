package com.canchasya.api.service;

import com.canchasya.api.dto.PartidoListadoResponse;
import com.canchasya.api.dto.PartidoPaginaResponse;

import com.canchasya.api.exception.ApiException;

import com.canchasya.api.model.EstadoPartido;
import com.canchasya.api.model.ModalidadPartido;
import com.canchasya.api.model.PartidoAbierto;
import com.canchasya.api.model.User;

import com.canchasya.api.repository.PartidoListadoRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import org.springframework.http.HttpStatus;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class PartidoListadoService {

    private final PartidoListadoRepository repositorio;

    private final Clock appClock;

    @Transactional(readOnly = true)
    public PartidoPaginaResponse listar(

        User usuario,
        Long ciudadId,
        ModalidadPartido modalidad,
        LocalDate fechaDesde,
        int pagina,
        int tamanio
    ) {

        if (usuario == null) {

            throw new ApiException(
                "Debes iniciar sesion.",
                HttpStatus.UNAUTHORIZED
            );
        }

        if (!usuario.isEnabled()) {

            throw new ApiException(
                "Usuario no habilitado.",
                HttpStatus.FORBIDDEN
            );
        }

        if (pagina < 0 || pagina > 10000) {

            throw new ApiException(
                "Pagina fuera del rango permitido.",
                HttpStatus.BAD_REQUEST
            );
        }

        if (tamanio < 1 || tamanio > 50) {

            throw new ApiException(
                "El tamanio debe estar entre 1 y 50.",
                HttpStatus.BAD_REQUEST
            );
        }

        if (ciudadId != null && ciudadId <= 0) {

            throw new ApiException(
                "Ciudad invalida.",
                HttpStatus.BAD_REQUEST
            );
        }

        LocalDateTime ahora =
            LocalDateTime.now(appClock);

        LocalDate hoy =
            ahora.toLocalDate();

        LocalDate desde =
            fechaDesde == null
                || fechaDesde.isBefore(hoy)
                    ? hoy
                    : fechaDesde;

        Page<PartidoAbierto> encontrados =
            repositorio.listar(

                EnumSet.of(
                    EstadoPartido.ABIERTO,
                    EstadoPartido.COMPLETO
                ),

                desde,
                hoy,

                ahora.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm:ss")),

                ciudadId,
                modalidad,

                PageRequest.of(
                    pagina,
                    tamanio
                )
            );

        List<Long> ids =
            encontrados.getContent()
                .stream()
                .map(PartidoAbierto::getId)
                .toList();

        Map<Long, Long> aceptados =
            new HashMap<>();

        if (!ids.isEmpty()) {

            for (Object[] fila :
                repositorio.contarAceptados(ids)) {

                Long partidoId =
                    ((Number) fila[0])
                        .longValue();

                Long cantidad =
                    ((Number) fila[1])
                        .longValue();

                aceptados.put(
                    partidoId,
                    cantidad
                );
            }
        }

        List<PartidoListadoResponse> contenido =
            encontrados.getContent()
                .stream()
                .map(partido ->
                    convertir(
                        partido,
                        aceptados.getOrDefault(
                            partido.getId(),
                            0L
                        )
                    )
                )
                .toList();

        return new PartidoPaginaResponse(

            contenido,

            encontrados.getNumber(),
            encontrados.getSize(),

            encontrados.getTotalElements(),
            encontrados.getTotalPages(),

            encontrados.isFirst(),
            encontrados.isLast()
        );
    }

    private PartidoListadoResponse convertir(

        PartidoAbierto partido,
        long aceptados
    ) {

        long disponibles = Math.max(
            0L,
            partido.getCuposTotales()
                - aceptados
        );

        return new PartidoListadoResponse(

            partido.getId(),
            partido.getTitulo(),
            partido.getDescripcion(),

            partido.getModalidad(),
            partido.getEstado(),
            partido.getTipoInscripcion(),

            partido.getFecha(),
            partido.getHoraInicio(),
            partido.getHoraFin(),

            partido.getCiudad().getId(),
            partido.getCiudad().getNombre(),
            partido.getCiudad().getProvincia(),
            partido.getUbicacion(),

            partido.getOrganizador().getId(),
            partido.getOrganizador().getName(),

            partido.getCuposTotales(),
            aceptados,
            disponibles,

            partido.getPrecioPorJugador(),

            partido.getReserva() != null
        );
    }
}
