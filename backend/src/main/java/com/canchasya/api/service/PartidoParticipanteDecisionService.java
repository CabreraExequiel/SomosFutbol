package com.canchasya.api.service;

import com.canchasya.api.dto.PartidoParticipanteGestionResponse;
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
import java.time.ZoneOffset;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class PartidoParticipanteDecisionService {

    private final PartidoAbiertoRepository partidos;

    private final PartidoParticipanteRepository participantes;

    private final PartidoEventoRepository eventos;

    private final UserRepository usuarios;

    private final Clock reloj;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PartidoParticipanteGestionResponse aceptar(

        User autenticado,

        Long partidoId,

        Long participanteId

    ) {

        User actor = verificarUsuario(autenticado);

        validarId(partidoId);

        validarId(participanteId);

        // El partido se bloquea antes de consultar
        // participantes, estados y cupos.

        PartidoAbierto partido = bloquearPartidoPropio(
            partidoId,
            actor
        );

        validarPartidoParaDecision(partido, false);

        PartidoParticipante participante =
            buscarPendiente(partido, participanteId);

        User jugador = participante.getUsuario();

        if (!jugador.isEnabled()) {

            throw error(
                "El jugador se encuentra suspendido.",
                HttpStatus.CONFLICT
            );
        }

        long aceptados =
            participantes.countByPartido_IdAndEstado(
                partidoId,
                EstadoParticipante.ACEPTADO
            );

        if (aceptados >= partido.getCuposTotales()) {

            throw error(
                "No quedan cupos disponibles.",
                HttpStatus.CONFLICT
            );
        }

        // Revalidar el horario y estado despues
        // de las consultas y antes de escribir.

        validarPartidoParaDecision(partido, false);

        participante.setEstado(
            EstadoParticipante.ACEPTADO
        );

        participante =
            participantes.saveAndFlush(participante);

        boolean completo =
            aceptados + 1L == partido.getCuposTotales();

        if (completo) {

            partido.setEstado(
                EstadoPartido.COMPLETO
            );
        }

        partido = actualizarVersion(partido);

        registrar(
            partido,
            actor,
            jugador,
            TipoEventoPartido.PARTICIPANTE_ACEPTADO,
            "Solicitud de inscripcion aceptada"
        );

        if (completo) {

            registrar(
                partido,
                actor,
                null,
                TipoEventoPartido.PARTIDO_COMPLETO,
                "Se ocuparon todos los cupos"
            );
        }

        return respuesta(partido, participante);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PartidoParticipanteGestionResponse rechazar(

        User autenticado,

        Long partidoId,

        Long participanteId

    ) {

        User actor = verificarUsuario(autenticado);

        validarId(partidoId);

        validarId(participanteId);

        PartidoAbierto partido = bloquearPartidoPropio(
            partidoId,
            actor
        );

        // Se permite resolver solicitudes pendientes
        // incluso cuando el partido esta completo.

        validarPartidoParaDecision(partido, true);

        PartidoParticipante participante =
            buscarPendiente(partido, participanteId);

        User jugador = participante.getUsuario();

        // Un rechazo no consume cupos y puede resolver
        // solicitudes de jugadores suspendidos.

        validarPartidoParaDecision(partido, true);

        participante.setEstado(
            EstadoParticipante.RECHAZADO
        );

        participante =
            participantes.saveAndFlush(participante);

        // No alterar el estado ABIERTO o COMPLETO
        // ni incrementar manualmente @Version.

        partido = actualizarVersion(partido);

        registrar(
            partido,
            actor,
            jugador,
            TipoEventoPartido.PARTICIPANTE_RECHAZADO,
            "Solicitud de inscripcion rechazada"
        );

        return respuesta(partido, participante);
    }

    private User verificarUsuario(User autenticado) {

        if (autenticado == null ||
            autenticado.getId() == null ||
            autenticado.getId() <= 0L) {

            throw error(
                "Necesitas iniciar sesion.",
                HttpStatus.UNAUTHORIZED
            );
        }

        User usuario =
            usuarios.findById(autenticado.getId())
                .orElseThrow(() -> error(
                    "Usuario no disponible.",
                    HttpStatus.UNAUTHORIZED
                ));

        if (!usuario.isEnabled()) {

            throw error(
                "Usuario suspendido.",
                HttpStatus.FORBIDDEN
            );
        }

        return usuario;
    }

    private void validarId(Long id) {

        if (id == null || id <= 0L) {

            throw error(
                "Identificador invalido.",
                HttpStatus.BAD_REQUEST
            );
        }
    }

    private PartidoAbierto bloquearPartidoPropio(

        Long partidoId,

        User actor

    ) {

        PartidoAbierto partido =
            partidos.findByIdForUpdate(partidoId)
                .orElseThrow(() -> error(
                    "Partido no encontrado.",
                    HttpStatus.NOT_FOUND
                ));

        if (!Objects.equals(
            partido.getOrganizador().getId(),
            actor.getId()
        )) {

            throw error(
                "No podes administrar este partido.",
                HttpStatus.FORBIDDEN
            );
        }

        return partido;
    }

    private void validarPartidoParaDecision(

        PartidoAbierto partido,

        boolean permitirCompleto

    ) {

        if (!partido.getOrganizador().isEnabled()) {

            throw error(
                "Organizador no disponible.",
                HttpStatus.CONFLICT
            );
        }

        if (partido.getReserva() != null) {

            throw error(
                "El partido esta vinculado a una reserva.",
                HttpStatus.CONFLICT
            );
        }

        if (partido.getTipoInscripcion() !=
            TipoInscripcionPartido.APROBACION) {

            throw error(
                "El partido no utiliza inscripcion por aprobacion.",
                HttpStatus.CONFLICT
            );
        }

        boolean estadoPermitido =
            partido.getEstado() == EstadoPartido.ABIERTO ||
            (
                permitirCompleto &&
                partido.getEstado() == EstadoPartido.COMPLETO
            );

        if (!estadoPermitido) {

            throw error(
                "El partido no admite esta operacion.",
                HttpStatus.CONFLICT
            );
        }

        LocalDateTime inicio = LocalDateTime.of(
            partido.getFecha(),
            partido.getHoraInicio()
        );

        if (!inicio.isAfter(LocalDateTime.now(reloj))) {

            throw error(
                "El partido ya alcanzo su horario de inicio.",
                HttpStatus.CONFLICT
            );
        }
    }

    private PartidoParticipante buscarPendiente(

        PartidoAbierto partido,

        Long participanteId

    ) {

        PartidoParticipante participante =
            participantes.findById(participanteId)
                .orElseThrow(() -> error(
                    "Participante no encontrado.",
                    HttpStatus.NOT_FOUND
                ));

        // No revelar participantes de otros partidos.

        if (!Objects.equals(
            participante.getPartido().getId(),
            partido.getId()
        )) {

            throw error(
                "Participante no encontrado.",
                HttpStatus.NOT_FOUND
            );
        }

        if (Objects.equals(
            participante.getUsuario().getId(),
            partido.getOrganizador().getId()
        )) {

            throw error(
                "No podes decidir sobre la participacion del organizador.",
                HttpStatus.CONFLICT
            );
        }

        if (participante.getEstado() !=
            EstadoParticipante.PENDIENTE) {

            throw error(
                "La solicitud no se encuentra pendiente.",
                HttpStatus.CONFLICT
            );
        }

        return participante;
    }

    private PartidoAbierto actualizarVersion(
        PartidoAbierto partido
    ) {

        // Hibernate administra @Version.
        // No incrementar manualmente la version.

        LocalDateTime marca =
            LocalDateTime.ofInstant(
                reloj.instant(),
                ZoneOffset.UTC
            );

        if (marca.equals(partido.getUpdatedAt())) {

            marca = marca.plusNanos(1000);
        }

        partido.setUpdatedAt(marca);

        return partidos.saveAndFlush(partido);
    }

    private void registrar(

        PartidoAbierto partido,

        User actor,

        User afectado,

        TipoEventoPartido tipo,

        String detalle

    ) {

        PartidoEvento evento = new PartidoEvento();

        evento.setPartido(partido);
        evento.setActor(actor);
        evento.setUsuarioAfectado(afectado);
        evento.setTipoEvento(tipo);
        evento.setDetalle(detalle);

        eventos.saveAndFlush(evento);
    }

    private PartidoParticipanteGestionResponse respuesta(

        PartidoAbierto partido,

        PartidoParticipante participante

    ) {

        long aceptados =
            participantes.countByPartido_IdAndEstado(
                partido.getId(),
                EstadoParticipante.ACEPTADO
            );

        long pendientes =
            participantes.countByPartido_IdAndEstado(
                partido.getId(),
                EstadoParticipante.PENDIENTE
            );

        return new PartidoParticipanteGestionResponse(

            partido.getId(),

            participante.getId(),

            participante.getUsuario().getId(),

            participante.getEstado(),

            participante.getPosicionPreferida(),

            partido.getEstado(),

            partido.getCuposTotales(),

            aceptados,

            pendientes,

            Math.max(
                0L,
                partido.getCuposTotales() - aceptados
            ),

            partido.getVersion()
        );
    }

    private ApiException error(

        String mensaje,

        HttpStatus estado

    ) {

        return new ApiException(mensaje, estado);
    }
}
