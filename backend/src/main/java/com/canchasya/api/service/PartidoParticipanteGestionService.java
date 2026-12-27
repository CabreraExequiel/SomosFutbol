package com.canchasya.api.service;

import com.canchasya.api.dto.PartidoParticipanteListadoResponse;
import com.canchasya.api.dto.PartidoParticipantePaginaResponse;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.EstadoParticipante;
import com.canchasya.api.model.PartidoAbierto;
import com.canchasya.api.model.PartidoParticipante;
import com.canchasya.api.model.User;
import com.canchasya.api.repository.PartidoAbiertoRepository;
import com.canchasya.api.repository.PartidoParticipanteRepository;
import com.canchasya.api.repository.UserRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

@Service
@RequiredArgsConstructor
public class PartidoParticipanteGestionService {

    private final PartidoAbiertoRepository partidos;

    private final PartidoParticipanteRepository participantes;

    private final UserRepository usuarios;

    @Transactional(
        readOnly = true,
        isolation = Isolation.REPEATABLE_READ
    )
    public PartidoParticipantePaginaResponse listar(

        User autenticado,

        Long partidoId,

        EstadoParticipante estado,

        int pagina,

        int tamanio

    ) {

        User organizador = verificarUsuario(autenticado);

        validarId(partidoId);

        validarPaginacion(pagina, tamanio);

        PartidoAbierto partido =
            partidos.findById(partidoId)
                .orElseThrow(() -> error(
                    "Partido no encontrado.",
                    HttpStatus.NOT_FOUND
                ));

        verificarOrganizador(partido, organizador);

        Pageable pageable = PageRequest.of(pagina, tamanio);

        Page<PartidoParticipante> resultado;

        if (estado == null) {

            resultado =
                participantes
                    .findByPartido_IdOrderByCreatedAtAscIdAsc(
                        partidoId,
                        pageable
                    );

        } else {

            resultado =
                participantes
                    .findByPartido_IdAndEstadoOrderByCreatedAtAscIdAsc(
                        partidoId,
                        estado,
                        pageable
                    );
        }

        long aceptados =
            participantes.countByPartido_IdAndEstado(
                partidoId,
                EstadoParticipante.ACEPTADO
            );

        long pendientes =
            participantes.countByPartido_IdAndEstado(
                partidoId,
                EstadoParticipante.PENDIENTE
            );

        long disponibles =
            Math.max(
                0L,
                partido.getCuposTotales() - aceptados
            );

        var contenido = resultado.getContent()
            .stream()
            .map(p -> representar(p, organizador.getId()))
            .toList();

        return new PartidoParticipantePaginaResponse(

            partido.getId(),

            partido.getVersion(),

            partido.getEstado(),

            partido.getTipoInscripcion(),

            partido.getCuposTotales(),

            aceptados,

            pendientes,

            disponibles,

            contenido,

            resultado.getNumber(),

            resultado.getSize(),

            resultado.getTotalElements(),

            resultado.getTotalPages(),

            resultado.isFirst(),

            resultado.isLast()
        );
    }

    private PartidoParticipanteListadoResponse representar(

        PartidoParticipante participante,

        Long organizadorId

    ) {

        User usuario = participante.getUsuario();

        return new PartidoParticipanteListadoResponse(

            participante.getId(),

            usuario.getId(),

            usuario.getName(),

            participante.getEstado(),

            participante.getPosicionPreferida(),

            Objects.equals(usuario.getId(), organizadorId),

            participante.getCreatedAt(),

            participante.getUpdatedAt()
        );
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

    private void verificarOrganizador(

        PartidoAbierto partido,

        User usuario

    ) {

        if (!Objects.equals(
            partido.getOrganizador().getId(),
            usuario.getId()
        )) {

            throw error(
                "No podes administrar los participantes de este partido.",
                HttpStatus.FORBIDDEN
            );
        }
    }

    private void validarId(Long partidoId) {

        if (partidoId == null || partidoId <= 0L) {

            throw error(
                "Identificador de partido invalido.",
                HttpStatus.BAD_REQUEST
            );
        }
    }

    private void validarPaginacion(int pagina, int tamanio) {

        if (pagina < 0 || tamanio < 1 || tamanio > 50 ||
            (long) pagina * tamanio > Integer.MAX_VALUE) {

            throw error(
                "Parametros de paginacion invalidos.",
                HttpStatus.BAD_REQUEST
            );
        }
    }

    private ApiException error(

        String mensaje,

        HttpStatus estado

    ) {

        return new ApiException(mensaje, estado);
    }
}
