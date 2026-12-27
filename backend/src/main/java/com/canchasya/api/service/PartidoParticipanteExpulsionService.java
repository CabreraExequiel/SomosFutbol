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
public class PartidoParticipanteExpulsionService {
    private final PartidoAbiertoRepository partidos;
    private final PartidoParticipanteRepository participantes;
    private final PartidoEventoRepository eventos;
    private final UserRepository usuarios;
    private final Clock reloj;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PartidoParticipanteGestionResponse expulsar(User autenticado, Long partidoId, Long participanteId) {
        if (autenticado == null || autenticado.getId() == null || autenticado.getId() <= 0)
            throw error("Necesitas iniciar sesion.", HttpStatus.UNAUTHORIZED);
        User actor = usuarios.findById(autenticado.getId())
            .orElseThrow(() -> error("Usuario no disponible.", HttpStatus.UNAUTHORIZED));
        if (!actor.isEnabled()) throw error("Usuario suspendido.", HttpStatus.FORBIDDEN);
        if (partidoId == null || partidoId <= 0 || participanteId == null || participanteId <= 0)
            throw error("Identificador invalido.", HttpStatus.BAD_REQUEST);

        PartidoAbierto partido = partidos.findByIdForUpdate(partidoId)
            .orElseThrow(() -> error("Partido no encontrado.", HttpStatus.NOT_FOUND));
        if (!Objects.equals(partido.getOrganizador().getId(), actor.getId()))
            throw error("No podes administrar este partido.", HttpStatus.FORBIDDEN);
        validarPartido(partido);
        PartidoParticipante participante = participantes.findById(participanteId)
            .orElseThrow(() -> error("Participante no encontrado.", HttpStatus.NOT_FOUND));
        if (!Objects.equals(participante.getPartido().getId(), partidoId))
            throw error("Participante no encontrado.", HttpStatus.NOT_FOUND);
        User jugador = participante.getUsuario();
        if (Objects.equals(jugador.getId(), actor.getId()))
            throw error("No podes expulsar al organizador.", HttpStatus.CONFLICT);
        // Una solicitud pendiente debe rechazarse, no expulsarse.
        // Se admite expulsar a un jugador suspendido para liberar su cupo.
        if (participante.getEstado() != EstadoParticipante.ACEPTADO)
            throw error("La participacion no admite la expulsion.", HttpStatus.CONFLICT);
        long aceptados = participantes.countByPartido_IdAndEstado(partidoId, EstadoParticipante.ACEPTADO);
        if (aceptados < 0 || aceptados > partido.getCuposTotales() ||
            aceptados == 0 ||
            (partido.getEstado() == EstadoPartido.COMPLETO && aceptados != partido.getCuposTotales()) ||
            (partido.getEstado() == EstadoPartido.ABIERTO && aceptados >= partido.getCuposTotales()))
            throw error("Los cupos del partido no son consistentes.", HttpStatus.CONFLICT);
        validarPartido(partido);
        boolean reabrir = partido.getEstado() == EstadoPartido.COMPLETO;
        participante.setEstado(EstadoParticipante.EXPULSADO);
        participante = participantes.saveAndFlush(participante);
        if (reabrir) partido.setEstado(EstadoPartido.ABIERTO);
        LocalDateTime marca = LocalDateTime.ofInstant(reloj.instant(), ZoneOffset.UTC);
        if (marca.equals(partido.getUpdatedAt())) marca = marca.plusNanos(1000);
        partido.setUpdatedAt(marca);
        partido = partidos.saveAndFlush(partido);
        registrar(partido, actor, jugador, TipoEventoPartido.PARTICIPANTE_EXPULSADO,
            "Expulsion de participante");
        if (reabrir) registrar(partido, actor, null, TipoEventoPartido.PARTIDO_REABIERTO,
            "Se libero un cupo por expulsion");
        long total = participantes.countByPartido_IdAndEstado(partidoId, EstadoParticipante.ACEPTADO);
        long pendientes = participantes.countByPartido_IdAndEstado(partidoId, EstadoParticipante.PENDIENTE);
        return new PartidoParticipanteGestionResponse(partidoId, participante.getId(), jugador.getId(),
            participante.getEstado(), participante.getPosicionPreferida(), partido.getEstado(),
            partido.getCuposTotales(), total, pendientes, partido.getCuposTotales() - total, partido.getVersion());
    }

    private void validarPartido(PartidoAbierto partido) {
        if (!partido.getOrganizador().isEnabled() || partido.getReserva() != null ||
            (partido.getEstado() != EstadoPartido.ABIERTO && partido.getEstado() != EstadoPartido.COMPLETO) ||
            (partido.getTipoInscripcion() != TipoInscripcionPartido.DIRECTA &&
             partido.getTipoInscripcion() != TipoInscripcionPartido.APROBACION) ||
            !LocalDateTime.of(partido.getFecha(), partido.getHoraInicio()).isAfter(LocalDateTime.now(reloj)))
            throw error("El partido no admite la expulsion.", HttpStatus.CONFLICT);
    }

    private void registrar(PartidoAbierto partido, User actor, User afectado,
                           TipoEventoPartido tipo, String detalle) {
        PartidoEvento evento = new PartidoEvento();
        evento.setPartido(partido);
        evento.setActor(actor);
        evento.setUsuarioAfectado(afectado);
        evento.setTipoEvento(tipo);
        evento.setDetalle(detalle);
        eventos.saveAndFlush(evento);
    }

    private ApiException error(String mensaje, HttpStatus estado) {
        return new ApiException(mensaje, estado);
    }
}
