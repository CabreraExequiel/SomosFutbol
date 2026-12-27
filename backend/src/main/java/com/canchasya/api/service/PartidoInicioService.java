package com.canchasya.api.service;
import com.canchasya.api.dto.*;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Objects;
@Service
@RequiredArgsConstructor
public class PartidoInicioService {
    private final PartidoAbiertoRepository partidos;
    private final PartidoParticipanteRepository participantes;
    private final PartidoEventoRepository eventos;
    private final UserRepository usuarios;
    private final Clock appClock;
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PartidoAdministracionResponse iniciar(User autenticado, Long id, PartidoIniciarRequest datos) {
        if (autenticado == null || autenticado.getId() == null || autenticado.getId() <= 0)
            throw error("Debes iniciar sesion.", HttpStatus.UNAUTHORIZED);
        if (!autenticado.isEnabled()) throw error("Usuario no habilitado.", HttpStatus.FORBIDDEN);
        User actor = usuarios.findById(autenticado.getId()).orElseThrow(() -> error("Usuario no habilitado.", HttpStatus.FORBIDDEN));
        if (!actor.isEnabled()) throw error("Usuario no habilitado.", HttpStatus.FORBIDDEN);
        if (id == null || id <= 0 || datos == null || datos.version() == null || datos.version() < 0 || !Boolean.TRUE.equals(datos.confirmar()))
            throw error("Solicitud de inicio invalida.", HttpStatus.BAD_REQUEST);
        PartidoAbierto p = partidos.findByIdForUpdate(id).orElseThrow(() -> error("Partido no encontrado.", HttpStatus.NOT_FOUND));
        if (!Objects.equals(p.getOrganizador().getId(), actor.getId())) throw error("No podes iniciar este partido.", HttpStatus.FORBIDDEN);
        validar(p);
        if (!Objects.equals(p.getVersion(), datos.version())) throw error("Actualiza los datos del partido.", HttpStatus.CONFLICT);
        long aceptados = participantes.countByPartido_IdAndEstado(id, EstadoParticipante.ACEPTADO);
        if (aceptados < 0 || aceptados > p.getCuposTotales() || (p.getEstado() == EstadoPartido.COMPLETO && aceptados != p.getCuposTotales()) || (p.getEstado() == EstadoPartido.ABIERTO && aceptados >= p.getCuposTotales()))
            throw error("Cupos inconsistentes.", HttpStatus.CONFLICT);
        long pendientes = participantes.countByPartido_IdAndEstado(id, EstadoParticipante.PENDIENTE);
        if (pendientes < 0) throw error("Solicitudes inconsistentes.", HttpStatus.CONFLICT);
        long rechazados = 0;
        while (rechazados < pendientes) {
            var pagina = participantes.findByPartido_IdAndEstadoOrderByCreatedAtAscIdAsc(
                id, EstadoParticipante.PENDIENTE, org.springframework.data.domain.PageRequest.of(0, 100));
            if (pagina.isEmpty()) throw error("Solicitudes inconsistentes.", HttpStatus.CONFLICT);
            for (PartidoParticipante solicitud : pagina.getContent()) {
                if (rechazados >= pendientes || solicitud.getEstado() != EstadoParticipante.PENDIENTE
                    || !Objects.equals(solicitud.getPartido().getId(), id)
                    || Objects.equals(solicitud.getUsuario().getId(), actor.getId()))
                    throw error("Solicitudes inconsistentes.", HttpStatus.CONFLICT);
                solicitud.setEstado(EstadoParticipante.RECHAZADO);
                participantes.saveAndFlush(solicitud);
                PartidoEvento rechazo = new PartidoEvento();
                rechazo.setPartido(p);
                rechazo.setActor(actor);
                rechazo.setUsuarioAfectado(solicitud.getUsuario());
                rechazo.setTipoEvento(TipoEventoPartido.PARTICIPANTE_RECHAZADO);
                rechazo.setDetalle("Solicitud rechazada automaticamente al iniciar el partido");
                eventos.saveAndFlush(rechazo);
                rechazados++;
            }
        }
        if (participantes.countByPartido_IdAndEstado(id, EstadoParticipante.PENDIENTE) != 0)
            throw error("Solicitudes inconsistentes.", HttpStatus.CONFLICT);
        validar(p);
        p.setEstado(EstadoPartido.EN_CURSO);
        p = partidos.saveAndFlush(p);
        PartidoEvento evento = new PartidoEvento();
        evento.setPartido(p);
        evento.setActor(actor);
        evento.setTipoEvento(TipoEventoPartido.PARTIDO_INICIADO);
        evento.setDetalle("Partido iniciado por el organizador");
        eventos.saveAndFlush(evento);
        PartidoListadoResponse resumen = new PartidoListadoResponse(p.getId(), p.getTitulo(), p.getDescripcion(), p.getModalidad(), p.getEstado(), p.getTipoInscripcion(), p.getFecha(), p.getHoraInicio(), p.getHoraFin(), p.getCiudad().getId(), p.getCiudad().getNombre(), p.getCiudad().getProvincia(), p.getUbicacion(), p.getOrganizador().getId(), p.getOrganizador().getName(), p.getCuposTotales(), aceptados, p.getCuposTotales() - aceptados, p.getPrecioPorJugador(), false);
        return new PartidoAdministracionResponse(resumen, p.getVersion(), false, false, "El estado actual no permite editar el partido.");
    }
    private void validar(PartidoAbierto p) {
        LocalDateTime ahora = LocalDateTime.now(appClock);
        if (p.getReserva() != null || (p.getEstado() != EstadoPartido.ABIERTO && p.getEstado() != EstadoPartido.COMPLETO) || ahora.isBefore(LocalDateTime.of(p.getFecha(), p.getHoraInicio())) || !ahora.isBefore(LocalDateTime.of(p.getFecha(), p.getHoraFin())))
            throw error("El partido no admite el inicio.", HttpStatus.CONFLICT);
    }
    private ApiException error(String mensaje, HttpStatus estado) { return new ApiException(mensaje, estado); }
}
