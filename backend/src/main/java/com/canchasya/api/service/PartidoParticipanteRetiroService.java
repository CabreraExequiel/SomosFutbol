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
public class PartidoParticipanteRetiroService {
    private final PartidoAbiertoRepository partidos;
    private final PartidoParticipanteRepository participantes;
    private final PartidoEventoRepository eventos;
    private final UserRepository usuarios;
    private final Clock reloj;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PartidoParticipanteGestionResponse retirar(User autenticado, Long partidoId) {
        if (autenticado == null || autenticado.getId() == null || autenticado.getId() <= 0)
            throw error("Necesitas iniciar sesion.", HttpStatus.UNAUTHORIZED);
        User actor = usuarios.findById(autenticado.getId())
            .orElseThrow(() -> error("Usuario no disponible.", HttpStatus.UNAUTHORIZED));
        if (!actor.isEnabled()) throw error("Usuario suspendido.", HttpStatus.FORBIDDEN);
        if (partidoId == null || partidoId <= 0)
            throw error("Identificador invalido.", HttpStatus.BAD_REQUEST);

        PartidoAbierto partido = partidos.findByIdForUpdate(partidoId)
            .orElseThrow(() -> error("Partido no encontrado.", HttpStatus.NOT_FOUND));
        if (Objects.equals(partido.getOrganizador().getId(), actor.getId()))
            throw error("El organizador no puede retirarse por esta operacion.", HttpStatus.CONFLICT);
        validarPartido(partido);
        PartidoParticipante participante = participantes.findByPartido_IdAndUsuario_Id(partidoId, actor.getId())
            .orElseThrow(() -> error("Participacion no encontrada.", HttpStatus.NOT_FOUND));
        if (!Objects.equals(participante.getUsuario().getId(), actor.getId()) ||
            !Objects.equals(participante.getPartido().getId(), partidoId))
            throw error("Participacion no encontrada.", HttpStatus.NOT_FOUND);
        EstadoParticipante anterior = participante.getEstado();
        if (anterior != EstadoParticipante.PENDIENTE && anterior != EstadoParticipante.ACEPTADO)
            throw error("La participacion no admite el retiro.", HttpStatus.CONFLICT);
        long aceptados = participantes.countByPartido_IdAndEstado(partidoId, EstadoParticipante.ACEPTADO);
        if (aceptados < 0 || aceptados > partido.getCuposTotales() ||
            (anterior == EstadoParticipante.ACEPTADO && aceptados == 0) ||
            (partido.getEstado() == EstadoPartido.COMPLETO && aceptados != partido.getCuposTotales()) ||
            (partido.getEstado() == EstadoPartido.ABIERTO && aceptados >= partido.getCuposTotales()))
            throw error("Los cupos del partido no son consistentes.", HttpStatus.CONFLICT);
        validarPartido(partido);
        boolean reabrir = anterior == EstadoParticipante.ACEPTADO && partido.getEstado() == EstadoPartido.COMPLETO;
        participante.setEstado(EstadoParticipante.RETIRADO);
        participante = participantes.saveAndFlush(participante);
        if (reabrir) partido.setEstado(EstadoPartido.ABIERTO);
        LocalDateTime marca = LocalDateTime.ofInstant(reloj.instant(), ZoneOffset.UTC);
        if (marca.equals(partido.getUpdatedAt())) marca = marca.plusNanos(1000);
        partido.setUpdatedAt(marca);
        partido = partidos.saveAndFlush(partido);
        registrar(partido, actor, actor, TipoEventoPartido.PARTICIPANTE_RETIRADO,
            "Retiro voluntario de participante");
        if (reabrir) registrar(partido, actor, null, TipoEventoPartido.PARTIDO_REABIERTO,
            "Se libero un cupo por retiro voluntario");
        long total = participantes.countByPartido_IdAndEstado(partidoId, EstadoParticipante.ACEPTADO);
        long pendientes = participantes.countByPartido_IdAndEstado(partidoId, EstadoParticipante.PENDIENTE);
        return new PartidoParticipanteGestionResponse(partidoId, participante.getId(), actor.getId(),
            participante.getEstado(), participante.getPosicionPreferida(), partido.getEstado(),
            partido.getCuposTotales(), total, pendientes, partido.getCuposTotales() - total, partido.getVersion());
    }

    private void validarPartido(PartidoAbierto partido) {
        if (!partido.getOrganizador().isEnabled() || partido.getReserva() != null ||
            (partido.getEstado() != EstadoPartido.ABIERTO && partido.getEstado() != EstadoPartido.COMPLETO) ||
            (partido.getTipoInscripcion() != TipoInscripcionPartido.DIRECTA &&
             partido.getTipoInscripcion() != TipoInscripcionPartido.APROBACION) ||
            !LocalDateTime.of(partido.getFecha(), partido.getHoraInicio()).isAfter(LocalDateTime.now(reloj)))
            throw error("El partido no admite el retiro.", HttpStatus.CONFLICT);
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
