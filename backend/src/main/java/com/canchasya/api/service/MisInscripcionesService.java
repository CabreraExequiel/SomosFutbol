package com.canchasya.api.service;

import com.canchasya.api.dto.MisInscripcionesPaginaResponse;
import com.canchasya.api.dto.MisInscripcionesPaginaResponse.Inscripcion;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.MisInscripcionesRepository;
import com.canchasya.api.repository.PartidoListadoRepository;
import com.canchasya.api.repository.UserRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MisInscripcionesService {
    public enum Vista { TODAS, ACTIVAS, HISTORIAL }

    private final UserRepository usuarios;
    private final MisInscripcionesRepository inscripciones;
    private final PartidoListadoRepository listado;
    private final Clock reloj;

    public MisInscripcionesService(UserRepository usuarios, MisInscripcionesRepository inscripciones,
                                   PartidoListadoRepository listado, Clock reloj) {
        this.usuarios = usuarios;
        this.inscripciones = inscripciones;
        this.listado = listado;
        this.reloj = reloj;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public MisInscripcionesPaginaResponse listar(User sesion, Vista vista,
            EstadoParticipante estado, int pagina, int tamanio) {
        if (sesion == null || sesion.getId() == null || sesion.getId() <= 0)
            throw new ApiException("Necesitas iniciar sesion.", HttpStatus.UNAUTHORIZED);
        if (!sesion.isEnabled()) throw denegado();
        if (vista == null || pagina < 0 || pagina > 10000 || tamanio < 1 || tamanio > 50)
            throw new ApiException("Vista o paginacion invalida.", HttpStatus.BAD_REQUEST);

        Long id = sesion.getId();
        User actor = usuarios.findById(id).orElseThrow(() ->
                new ApiException("Usuario no disponible.", HttpStatus.UNAUTHORIZED));
        if (!actor.isEnabled() || !id.equals(actor.getId())) throw denegado();

        LocalDateTime ahora = LocalDateTime.now(reloj).withNano(0);
        PageRequest solicitud = PageRequest.of(pagina, tamanio);
        Page<PartidoParticipante> filas = switch (vista) {
            case TODAS -> inscripciones.todas(id, estado, solicitud);
            case ACTIVAS -> inscripciones.activas(id, estado,
                    ahora.toLocalDate(), ahora.toLocalTime(), solicitud);
            case HISTORIAL -> inscripciones.historial(id, estado,
                    ahora.toLocalDate(), ahora.toLocalTime(), solicitud);
        };

        Set<Long> ids = new LinkedHashSet<>();
        for (PartidoParticipante fila : filas) {
            if (fila.getUsuario() == null || !id.equals(fila.getUsuario().getId())
                    || fila.getPartido() == null || fila.getPartido().getOrganizador() == null
                    || id.equals(fila.getPartido().getOrganizador().getId())) throw denegado();
            if (!ids.add(fila.getPartido().getId())) throw inconsistente();
        }

        Map<Long, Long> aceptados = new HashMap<>();
        if (!ids.isEmpty()) {
            for (Object[] par : listado.contarAceptados(ids)) {
                long partidoId = ((Number) par[0]).longValue();
                long cantidad = ((Number) par[1]).longValue();
                if (!ids.contains(partidoId) || aceptados.put(partidoId, cantidad) != null)
                    throw inconsistente();
            }
        }
        List<Inscripcion> contenido = filas.stream()
                .map(f -> resumir(f, ahora, aceptados.getOrDefault(f.getPartido().getId(), 0L)))
                .toList();
        return new MisInscripcionesPaginaResponse(contenido, filas.getNumber(), filas.getSize(),
                filas.getTotalElements(), filas.getTotalPages(), filas.isFirst(), filas.isLast());
    }

    private Inscripcion resumir(PartidoParticipante fila, LocalDateTime ahora, long aceptados) {
        PartidoAbierto p = fila.getPartido();
        int total = p.getCuposTotales();
        if (aceptados < 0 || aceptados > total
                || (fila.getEstado() == EstadoParticipante.ACEPTADO && aceptados == 0))
            throw inconsistente();
        boolean activa = activa(fila, ahora);
        // Sin datos de terceros, reserva, historial de eventos ni acciones de gestion.
        return new Inscripcion(p.getId(), p.getTitulo(), p.getModalidad(), p.getFecha(),
                p.getHoraInicio(), p.getHoraFin(), p.getCiudad().getNombre(),
                p.getCiudad().getProvincia(), activa ? p.getUbicacion() : null,
                p.getPrecioPorJugador(), p.getEstado(), p.getTipoInscripcion(),
                fila.getEstado(), fila.getPosicionPreferida(), total, aceptados,
                total - aceptados, activa, p.getVersion());
    }

    static boolean activa(PartidoParticipante fila, LocalDateTime ahora) {
        PartidoAbierto p = fila.getPartido();
        if (p.getEstado() == EstadoPartido.CANCELADO || p.getEstado() == EstadoPartido.FINALIZADO)
            return false;
        return switch (fila.getEstado()) {
            case ACEPTADO -> p.getFecha().atTime(p.getHoraFin()).isAfter(ahora);
            case PENDIENTE -> p.getEstado() != EstadoPartido.EN_CURSO
                    && p.getFecha().atTime(p.getHoraInicio()).isAfter(ahora);
            default -> false;
        };
    }

    private ApiException denegado() {
        return new ApiException("Usuario no habilitado.", HttpStatus.FORBIDDEN);
    }

    private ApiException inconsistente() {
        return new ApiException("No se pudo verificar la participacion.", HttpStatus.CONFLICT);
    }
}
