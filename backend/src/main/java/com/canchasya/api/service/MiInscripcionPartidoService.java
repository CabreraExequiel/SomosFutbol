package com.canchasya.api.service;

import com.canchasya.api.dto.MiInscripcionPartidoResponse;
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
public class MiInscripcionPartidoService {
    private final PartidoAbiertoRepository partidos;
    private final PartidoParticipanteRepository participantes;
    private final UserRepository usuarios;
    private final Clock reloj;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public MiInscripcionPartidoResponse consultar(User autenticado, Long partidoId) {
        if (autenticado == null || autenticado.getId() == null || autenticado.getId() <= 0)
            throw new ApiException("Necesitas iniciar sesion.", HttpStatus.UNAUTHORIZED);
        User actor = usuarios.findById(autenticado.getId())
            .orElseThrow(() -> new ApiException("Usuario no disponible.", HttpStatus.UNAUTHORIZED));
        if (!actor.isEnabled()) throw new ApiException("Usuario suspendido.", HttpStatus.FORBIDDEN);
        if (partidoId == null || partidoId <= 0)
            throw new ApiException("Identificador invalido.", HttpStatus.BAD_REQUEST);
        PartidoAbierto p = partidos.findById(partidoId).orElseThrow(this::noEncontrado);
        boolean organizador = Objects.equals(p.getOrganizador().getId(), actor.getId());
        PartidoParticipante propio = participantes.findByPartido_IdAndUsuario_Id(partidoId, actor.getId()).orElse(null);
        if (propio != null && (!Objects.equals(propio.getUsuario().getId(), actor.getId()) ||
            !Objects.equals(propio.getPartido().getId(), partidoId))) throw noEncontrado();
        boolean vigente = p.getOrganizador().isEnabled() &&
            (p.getEstado() == EstadoPartido.ABIERTO || p.getEstado() == EstadoPartido.COMPLETO) &&
            LocalDateTime.of(p.getFecha(), p.getHoraInicio()).isAfter(LocalDateTime.now(reloj));
        // Ajenos a un encuentro no visible no pueden consultar su historial.
        if (!vigente && !organizador && propio == null) throw noEncontrado();
        long aceptados = participantes.countByPartido_IdAndEstado(partidoId, EstadoParticipante.ACEPTADO);
        int cupos = p.getCuposTotales();
        EstadoParticipante estado = propio == null ? null : propio.getEstado();
        boolean consistente = aceptados >= 0 && aceptados <= cupos &&
            (estado != EstadoParticipante.ACEPTADO || aceptados > 0) &&
            (p.getEstado() != EstadoPartido.COMPLETO || aceptados == cupos) &&
            (p.getEstado() != EstadoPartido.ABIERTO || aceptados < cupos);
        boolean operativo = vigente && !organizador && p.getReserva() == null && consistente &&
            (p.getTipoInscripcion() == TipoInscripcionPartido.DIRECTA || p.getTipoInscripcion() == TipoInscripcionPartido.APROBACION);
        boolean inscribir = operativo && p.getEstado() == EstadoPartido.ABIERTO &&
            aceptados < cupos && (propio == null || estado == EstadoParticipante.RETIRADO);
        boolean retirar = operativo && (estado == EstadoParticipante.PENDIENTE || estado == EstadoParticipante.ACEPTADO);
        return new MiInscripcionPartidoResponse(partidoId, actor.getId(), propio == null ? null : propio.getId(),
            estado, propio == null ? null : propio.getPosicionPreferida(), organizador,
            p.getEstado(), p.getTipoInscripcion(), cupos, aceptados, Math.max(0L, cupos - aceptados),
            p.getVersion(), inscribir, retirar);
    }

    private ApiException noEncontrado() {
        return new ApiException("Partido no encontrado.", HttpStatus.NOT_FOUND);
    }
}
