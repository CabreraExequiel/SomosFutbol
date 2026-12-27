package com.canchasya.api.repository;

import com.canchasya.api.model.EstadoParticipante;
import com.canchasya.api.model.PartidoParticipante;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PartidoParticipanteRepository
        extends JpaRepository<PartidoParticipante, Long> {

    Optional<PartidoParticipante> findByPartido_IdAndUsuario_Id(
        Long partidoId,
        Long usuarioId
    );

    boolean existsByPartido_IdAndUsuario_Id(
        Long partidoId,
        Long usuarioId
    );

    long countByPartido_IdAndEstado(
        Long partidoId,
        EstadoParticipante estado
    );

    Page<PartidoParticipante>
        findByPartido_IdAndEstadoOrderByCreatedAtAscIdAsc(
            Long partidoId,
            EstadoParticipante estado,
            Pageable pageable
        );

    Page<PartidoParticipante>
        findByPartido_IdOrderByCreatedAtAscIdAsc(
            Long partidoId,
            Pageable pageable
        );

    Page<PartidoParticipante>
        findByUsuario_IdOrderByCreatedAtDescIdDesc(
            Long usuarioId,
            Pageable pageable
        );

    Page<PartidoParticipante>
        findByUsuario_IdAndEstadoOrderByCreatedAtDescIdDesc(
            Long usuarioId,
            EstadoParticipante estado,
            Pageable pageable
        );
}
