package com.canchasya.api.service;

import com.canchasya.api.dto.PartidoCrearRequest;
import com.canchasya.api.dto.PartidoListadoResponse;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class PartidoCreacionService {

    private final PartidoAbiertoRepository partidos;

    private final PartidoParticipanteRepository participantes;

    private final PartidoEventoRepository eventos;

    private final UserRepository usuarios;

    private final CiudadRepository ciudades;

    private final Clock appClock;

    @Transactional
    public PartidoListadoResponse crear(

        User autenticado,
        PartidoCrearRequest datos

    ) {

        if (autenticado == null ||
            autenticado.getId() == null) {

            throw error(
                "Debes iniciar sesion.",
                HttpStatus.UNAUTHORIZED
            );
        }

        if (!autenticado.isEnabled()) {

            throw error(
                "Usuario no habilitado.",
                HttpStatus.FORBIDDEN
            );
        }

        User organizador = usuarios
            .findById(autenticado.getId())
            .orElseThrow(() -> error(
                "Usuario no habilitado.",
                HttpStatus.FORBIDDEN
            ));

        if (!organizador.isEnabled()) {

            throw error(
                "Usuario no habilitado.",
                HttpStatus.FORBIDDEN
            );
        }

        validar(datos);

        Ciudad ciudad = ciudades
            .findById(datos.ciudadId())
            .orElseThrow(() -> error(
                "La ciudad seleccionada no existe.",
                HttpStatus.BAD_REQUEST
            ));

        PartidoAbierto partido =
            new PartidoAbierto();

        partido.setOrganizador(organizador);
        partido.setCiudad(ciudad);

        partido.setReserva(null);

        partido.setTitulo(
            datos.titulo().strip()
        );

        partido.setDescripcion(
            textoOpcional(datos.descripcion())
        );

        partido.setModalidad(
            datos.modalidad()
        );

        partido.setUbicacion(
            datos.ubicacion().strip()
        );

        partido.setFecha(datos.fecha());

        partido.setHoraInicio(
            datos.horaInicio()
        );

        partido.setHoraFin(
            datos.horaFin()
        );

        partido.setCuposTotales(
            datos.cuposTotales()
        );

        partido.setPrecioPorJugador(
            datos.precioPorJugador()
        );

        partido.setTipoInscripcion(
            datos.tipoInscripcion()
        );

        partido.setEstado(
            EstadoPartido.ABIERTO
        );

        partido = partidos.saveAndFlush(partido);

        registrarEvento(
            partido,
            organizador,
            null,
            TipoEventoPartido.PARTIDO_CREADO,
            "Partido independiente creado"
        );

        long aceptados = 0L;

        if (Boolean.TRUE.equals(
            datos.organizadorParticipa()
        )) {

            PartidoParticipante participante =
                new PartidoParticipante();

            participante.setPartido(partido);

            participante.setUsuario(organizador);

            participante.setEstado(
                EstadoParticipante.ACEPTADO
            );

            participante.setPosicionPreferida(
                PosicionJugador.CUALQUIERA
            );

            participantes.saveAndFlush(
                participante
            );

            registrarEvento(
                partido,
                organizador,
                organizador,
                TipoEventoPartido.PARTICIPANTE_ACEPTADO,
                "El organizador participa en el partido"
            );

            aceptados = 1L;
        }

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

            ciudad.getId(),
            ciudad.getNombre(),
            ciudad.getProvincia(),
            partido.getUbicacion(),

            organizador.getId(),
            organizador.getName(),

            partido.getCuposTotales(),
            aceptados,
            partido.getCuposTotales() - aceptados,

            partido.getPrecioPorJugador(),

            false
        );
    }

    private void validar(
        PartidoCrearRequest datos
    ) {

        if (datos == null) {
            throw invalido("Solicitud requerida.");
        }

        validarTexto(
            datos.titulo(),
            120,
            "Titulo"
        );

        validarTexto(
            datos.ubicacion(),
            255,
            "Ubicacion"
        );

        if (datos.descripcion() != null &&
            datos.descripcion().length() > 2000) {

            throw invalido(
                "La descripcion supera los 2000 caracteres."
            );
        }

        if (datos.modalidad() == null ||
            datos.tipoInscripcion() == null ||
            datos.organizadorParticipa() == null) {

            throw invalido(
                "Completa los datos obligatorios."
            );
        }

        if (datos.ciudadId() == null ||
            datos.ciudadId() <= 0) {

            throw invalido(
                "Ciudad invalida."
            );
        }

        Integer cupos =
            datos.cuposTotales();

        int maximo =
            datos.modalidad().getCuposMaximos();

        if (cupos == null ||
            cupos < 2 ||
            cupos > maximo) {

            throw invalido(
                "Los cupos deben estar entre 2 y "
                    + maximo + "."
            );
        }

        if (datos.fecha() == null ||
            datos.horaInicio() == null ||
            datos.horaFin() == null) {

            throw invalido(
                "Fecha y horarios obligatorios."
            );
        }

        LocalTime inicio =
            datos.horaInicio();

        LocalTime fin =
            datos.horaFin();

        if (inicio.getNano() != 0 ||
            fin.getNano() != 0 ||
            inicio.getSecond() != 0 ||
            fin.getSecond() != 0) {

            throw invalido(
                "Los horarios deben expresarse en horas y minutos."
            );
        }

        if (!fin.isAfter(inicio)) {

            throw invalido(
                "La hora final debe ser posterior al inicio."
            );
        }

        LocalDateTime comienzo =
            LocalDateTime.of(
                datos.fecha(),
                inicio
            );

        LocalDateTime ahora =
            LocalDateTime.now(appClock);

        if (!comienzo.isAfter(ahora)) {

            throw invalido(
                "El partido debe comenzar en el futuro."
            );
        }

        // Limite operativo para evitar fechas extremas.
        if (datos.fecha().isAfter(
            ahora.toLocalDate().plusYears(1)
        )) {

            throw invalido(
                "No podes programar partidos con mas de un anio de anticipacion."
            );
        }

        BigDecimal precio =
            datos.precioPorJugador();

        if (precio != null) {

            if (precio.signum() < 0 ||
                precio.scale() > 2 ||
                precio.compareTo(
                    new BigDecimal("9999999999.99")
                ) > 0) {

                throw invalido(
                    "Precio por jugador invalido."
                );
            }
        }
    }

    private void registrarEvento(

        PartidoAbierto partido,

        User actor,

        User afectado,

        TipoEventoPartido tipo,

        String detalle

    ) {

        PartidoEvento evento =
            new PartidoEvento();

        evento.setPartido(partido);

        evento.setActor(actor);

        evento.setUsuarioAfectado(afectado);

        evento.setTipoEvento(tipo);

        evento.setDetalle(detalle);

        eventos.saveAndFlush(evento);
    }

    private void validarTexto(

        String texto,
        int maximo,
        String campo

    ) {

        if (texto == null ||
            texto.isBlank() ||
            texto.length() > maximo) {

            throw invalido(
                campo + " invalido."
            );
        }
    }

    private String textoOpcional(
        String texto
    ) {

        if (texto == null ||
            texto.isBlank()) {

            return null;
        }

        return texto.strip();
    }

    private ApiException invalido(
        String mensaje
    ) {

        return error(
            mensaje,
            HttpStatus.BAD_REQUEST
        );
    }

    private ApiException error(

        String mensaje,
        HttpStatus estado

    ) {

        return new ApiException(
            mensaje,
            estado
        );
    }
}
