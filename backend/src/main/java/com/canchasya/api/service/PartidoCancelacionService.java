package com.canchasya.api.service;

import com.canchasya.api.dto.PartidoCancelarRequest;
import com.canchasya.api.dto.PartidoAdministracionResponse;
import com.canchasya.api.dto.PartidoListadoResponse;

import com.canchasya.api.exception.ApiException;

import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

import java.util.Objects;

@Service
@RequiredArgsConstructor
public class PartidoCancelacionService {

    private final PartidoAbiertoRepository partidos;

    private final PartidoParticipanteRepository participantes;

    private final PartidoEventoRepository eventos;

    private final UserRepository usuarios;

    private final Clock appClock;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PartidoAdministracionResponse cancelar(

        User autenticado,

        Long partidoId,

        PartidoCancelarRequest datos

    ) {

        // =================================================
        // AUTENTICACION
        // =================================================

        User organizador =
            verificarUsuario(autenticado);

        if (partidoId == null ||
            partidoId <= 0L) {

            throw error(

                "Identificador de partido invalido.",

                HttpStatus.BAD_REQUEST
            );
        }

        // =================================================
        // BLOQUEO DEL PARTIDO
        // =================================================

        PartidoAbierto partido =
            partidos.findByIdForUpdate(partidoId)
                .orElseThrow(() -> error(

                    "Partido no encontrado.",

                    HttpStatus.NOT_FOUND
                ));

        // =================================================
        // AUTORIZACION
        // =================================================

        if (!Objects.equals(

            partido.getOrganizador().getId(),

            organizador.getId()

        )) {

            throw error(

                "No podes cancelar este partido.",

                HttpStatus.FORBIDDEN
            );
        }

        // =================================================
        // VALIDACION DE LA SOLICITUD
        // =================================================

        validarSolicitud(datos);

        // =================================================
        // ESTADO Y HORARIO
        // =================================================

        verificarCancelacionPermitida(partido);

        // =================================================
        // CONTROL DE VERSION
        // =================================================

        if (!Objects.equals(

            partido.getVersion(),

            datos.version()

        )) {

            throw error(

                "El partido fue modificado. Actualiza los datos antes de continuar.",

                HttpStatus.CONFLICT
            );
        }

        // =================================================
        // CONSERVAR PARTICIPANTES
        // =================================================

        long aceptados =
            participantes.countByPartido_IdAndEstado(

                partido.getId(),

                EstadoParticipante.ACEPTADO
            );

        // Revalidar el horario inmediatamente
        // antes de modificar el encuentro.

        verificarCancelacionPermitida(partido);

        // =================================================
        // CANCELACION LOGICA
        // =================================================

        partido.setEstado(
            EstadoPartido.CANCELADO
        );

        PartidoAbierto cancelado =
            partidos.saveAndFlush(partido);

        // =================================================
        // AUDITORIA TRANSACCIONAL
        // =================================================

        PartidoEvento evento =
            new PartidoEvento();

        evento.setPartido(cancelado);

        evento.setActor(organizador);

        evento.setTipoEvento(
            TipoEventoPartido.PARTIDO_CANCELADO
        );

        String motivo =
            datos.motivo();

        if (motivo == null ||
            motivo.isBlank()) {

            evento.setDetalle(

                "Partido cancelado por el organizador"
            );

        } else {

            evento.setDetalle(

                "Partido cancelado por el organizador. Motivo: "
                    + motivo.strip()
            );
        }

        eventos.saveAndFlush(evento);

        // =================================================
        // RESPUESTA
        // =================================================

        return respuesta(

            cancelado,

            aceptados
        );
    }

    private User verificarUsuario(
        User autenticado
    ) {

        if (autenticado == null ||
            autenticado.getId() == null ||
            autenticado.getId() <= 0L) {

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

        User usuario =
            usuarios.findById(

                autenticado.getId()

            ).orElseThrow(() -> error(

                "Usuario no habilitado.",

                HttpStatus.FORBIDDEN
            ));

        if (!usuario.isEnabled()) {

            throw error(

                "Usuario no habilitado.",

                HttpStatus.FORBIDDEN
            );
        }

        return usuario;
    }

    private void validarSolicitud(
        PartidoCancelarRequest datos
    ) {

        if (datos == null) {

            throw error(

                "Solicitud requerida.",

                HttpStatus.BAD_REQUEST
            );
        }

        if (!Boolean.TRUE.equals(
            datos.confirmar()
        )) {

            throw error(

                "Debes confirmar la cancelacion.",

                HttpStatus.BAD_REQUEST
            );
        }

        if (datos.version() == null ||
            datos.version() < 0L) {

            throw error(

                "Version del partido invalida.",

                HttpStatus.BAD_REQUEST
            );
        }

        if (datos.motivo() != null &&
            datos.motivo().length() > 500) {

            throw error(

                "El motivo supera los 500 caracteres.",

                HttpStatus.BAD_REQUEST
            );
        }
    }

    private void verificarCancelacionPermitida(
        PartidoAbierto partido
    ) {

        if (partido.getEstado()
                == EstadoPartido.CANCELADO) {

            throw error(

                "El partido ya esta cancelado.",

                HttpStatus.CONFLICT
            );
        }

        if (partido.getEstado()
                != EstadoPartido.ABIERTO

            && partido.getEstado()
                != EstadoPartido.COMPLETO) {

            throw error(

                "El estado actual no permite cancelar el partido.",

                HttpStatus.CONFLICT
            );
        }

        LocalDateTime ahora =
            LocalDateTime.now(appClock);

        LocalDateTime inicio =
            LocalDateTime.of(

                partido.getFecha(),

                partido.getHoraInicio()
            );

        if (!inicio.isAfter(ahora)) {

            throw error(

                "El horario de inicio ya fue alcanzado.",

                HttpStatus.CONFLICT
            );
        }

        if (partido.getReserva() != null) {

            throw error(

                "La cancelacion de partidos vinculados a reservas todavia no esta habilitada.",

                HttpStatus.CONFLICT
            );
        }
    }

    private PartidoAdministracionResponse respuesta(

        PartidoAbierto partido,

        long aceptados

    ) {

        PartidoListadoResponse resumen =
            new PartidoListadoResponse(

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

                Math.max(
                    0L,
                    partido.getCuposTotales() - aceptados
                ),

                partido.getPrecioPorJugador(),

                partido.getReserva() != null
            );

        return new PartidoAdministracionResponse(

            resumen,

            partido.getVersion(),

            false,

            false,

            "El estado actual no permite editar el partido."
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
