package com.canchasya.api.repository;

import com.canchasya.api.model.EstadoPartido;
import com.canchasya.api.model.ModalidadPartido;
import com.canchasya.api.model.PartidoAbierto;


import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Optional;

public interface PartidoAbiertoRepository
        extends JpaRepository<PartidoAbierto, Long> {

    @Query(
        value = "SELECT * FROM partidos_abiertos WHERE id = :id FOR UPDATE",
        nativeQuery = true
    )
    Optional<PartidoAbierto> findByIdForUpdate(
        @Param("id") Long id
    );

    Optional<PartidoAbierto> findByReserva_Id(
        Long reservaId
    );

    boolean existsByReserva_Id(
        Long reservaId
    );

    Page<PartidoAbierto>
        findByOrganizador_IdOrderByFechaDescHoraInicioDescIdDesc(
            Long organizadorId,
            Pageable pageable
        );

    @Query("""
        SELECT p
        FROM PartidoAbierto p
        WHERE p.estado IN :estados
          AND p.fecha >= :fechaDesde
          AND (:ciudadId IS NULL OR p.ciudad.id = :ciudadId)
          AND (:modalidad IS NULL OR p.modalidad = :modalidad)
        ORDER BY p.fecha ASC, p.horaInicio ASC, p.id ASC
        """)
    Page<PartidoAbierto> buscarPartidos(
        @Param("estados") Collection<EstadoPartido> estados,
        @Param("fechaDesde") LocalDate fechaDesde,
        @Param("ciudadId") Long ciudadId,
        @Param("modalidad") ModalidadPartido modalidad,
        Pageable pageable
    );
}
