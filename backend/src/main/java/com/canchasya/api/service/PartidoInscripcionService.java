package com.canchasya.api.service;

import com.canchasya.api.dto.*;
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
public class PartidoInscripcionService {
    private final PartidoAbiertoRepository partidos;
    private final PartidoParticipanteRepository participantes;
    private final PartidoEventoRepository eventos;
    private final UserRepository usuarios;
    private final Clock reloj;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PartidoInscripcionResponse inscribir(User autenticado, Long partidoId,
                                                PartidoInscripcionRequest datos) {
        if (autenticado == null || autenticado.getId() == null || autenticado.getId() <= 0)
            throw error("Necesitas iniciar sesion", HttpStatus.UNAUTHORIZED);
        User jugador = usuarios.findById(autenticado.getId())
            .orElseThrow(() -> error("Usuario no disponible", HttpStatus.UNAUTHORIZED));
        if (!jugador.isEnabled())
            throw error("Usuario suspendido", HttpStatus.FORBIDDEN);
        if (partidoId == null || partidoId <= 0 || datos == null || datos.posicionPreferida() == null)
            throw error("Datos de inscripcion invalidos", HttpStatus.BAD_REQUEST);

        PartidoAbierto partido = partidos.findByIdForUpdate(partidoId)
            .orElseThrow(() -> error("Partido no encontrado", HttpStatus.NOT_FOUND));
        if (Objects.equals(partido.getOrganizador().getId(), jugador.getId()))
            throw error("El organizador no puede inscribirse por esta operacion", HttpStatus.CONFLICT);
        validarDisponible(partido);
        TipoInscripcionPartido tipo = partido.getTipoInscripcion();
        if (tipo != TipoInscripcionPartido.DIRECTA &&
            tipo != TipoInscripcionPartido.APROBACION)
            throw error("Modalidad de inscripcion no valida", HttpStatus.CONFLICT);
        boolean directa = tipo == TipoInscripcionPartido.DIRECTA;

        var anterior = participantes.findByPartido_IdAndUsuario_Id(partidoId, jugador.getId());
        if (anterior.isPresent() && anterior.get().getEstado() != EstadoParticipante.RETIRADO)
            throw error("Ya existe una inscripcion que no admite esta operacion", HttpStatus.CONFLICT);
        long aceptados = participantes.countByPartido_IdAndEstado(partidoId, EstadoParticipante.ACEPTADO);
        if (aceptados >= partido.getCuposTotales())
            throw error("No quedan cupos disponibles", HttpStatus.CONFLICT);
        // Revalidar el horario luego de obtener el bloqueo y consultar los cupos.
        validarDisponible(partido);
        PartidoParticipante participante = anterior.orElseGet(PartidoParticipante::new);
        participante.setPartido(partido);
        participante.setUsuario(jugador);
        participante.setEstado(directa
            ? EstadoParticipante.ACEPTADO
            : EstadoParticipante.PENDIENTE);
        participante.setPosicionPreferida(datos.posicionPreferida());
        participante = participantes.saveAndFlush(participante);

        long total = aceptados + (directa ? 1 : 0);
        boolean completo = directa && total == partido.getCuposTotales();
        if (completo) partido.setEstado(EstadoPartido.COMPLETO);
        // Marcar la entidad como modificada incluso cuando sigue ABIERTO.
        // Hibernate gestiona @Version y el callback @PreUpdate.
        LocalDateTime marca = LocalDateTime.ofInstant(reloj.instant(), ZoneOffset.UTC);
        if (marca.equals(partido.getUpdatedAt())) marca = marca.plusNanos(1000);
        partido.setUpdatedAt(marca);
        partido = partidos.saveAndFlush(partido);
        if (directa) {
            registrar(partido, jugador, jugador,
                TipoEventoPartido.PARTICIPANTE_ACEPTADO,
                anterior.isPresent() ? "Reinscripcion directa" : "Inscripcion directa");
        } else {
            registrar(partido, jugador, jugador,
                TipoEventoPartido.SOLICITUD_ENVIADA,
                anterior.isPresent()
                    ? "Nueva solicitud de inscripcion por aprobacion"
                    : "Solicitud de inscripcion por aprobacion");
        }
        if (completo) registrar(partido, jugador, null, TipoEventoPartido.PARTIDO_COMPLETO,
            "Se ocuparon todos los cupos");
        return new PartidoInscripcionResponse(participante.getId(), partidoId,
            participante.getEstado(), participante.getPosicionPreferida(), partido.getEstado(),
            total, partido.getCuposTotales() - total, partido.getVersion(), anterior.isPresent());
    }

    private void validarDisponible(PartidoAbierto partido) {
        if (!partido.getOrganizador().isEnabled() || partido.getReserva() != null ||
            partido.getEstado() != EstadoPartido.ABIERTO ||
            !LocalDateTime.of(partido.getFecha(), partido.getHoraInicio()).isAfter(LocalDateTime.now(reloj)))
            throw error("El partido no admite inscripciones", HttpStatus.CONFLICT);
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
