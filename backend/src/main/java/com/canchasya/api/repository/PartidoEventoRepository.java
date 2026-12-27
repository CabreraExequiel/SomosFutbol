package com.canchasya.api.repository;

import com.canchasya.api.model.PartidoEvento;
import com.canchasya.api.model.TipoEventoPartido;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PartidoEventoRepository
        extends JpaRepository<PartidoEvento, Long> {

    Page<PartidoEvento>
        findByPartido_IdOrderByCreatedAtDescIdDesc(
            Long partidoId,
            Pageable pageable
        );

    Page<PartidoEvento>
        findByPartido_IdAndTipoEventoOrderByCreatedAtDescIdDesc(
            Long partidoId,
            TipoEventoPartido tipoEvento,
            Pageable pageable
        );

    long countByPartido_Id(
        Long partidoId
    );
}
