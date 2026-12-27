package com.canchasya.api.repository;

import com.canchasya.api.model.PartidoAbierto;
import com.canchasya.api.model.EstadoPartido;
import com.canchasya.api.model.ModalidadPartido;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface PartidoListadoRepository
    extends Repository<PartidoAbierto, Long> {

    @Query(
        value = """
            SELECT p
            FROM PartidoAbierto p
            JOIN FETCH p.organizador o
            JOIN FETCH p.ciudad c
            WHERE p.estado IN :estados
            AND o.suspendido = false
            AND p.fecha >= :fechaDesde
            AND (
                p.fecha > :hoy
                OR (
                    p.fecha = :hoy
                    AND p.horaInicio > cast(:horaActual as LocalTime)
                )
            )
            AND (
                :ciudadId IS NULL
                OR c.id = :ciudadId
            )
            AND (
                :modalidad IS NULL
                OR p.modalidad = :modalidad
            )
            ORDER BY p.fecha ASC,
                     p.horaInicio ASC,
                     p.id ASC
            """,

        countQuery = """
            SELECT COUNT(p)
            FROM PartidoAbierto p
            JOIN p.organizador o
            JOIN p.ciudad c
            WHERE p.estado IN :estados
            AND o.suspendido = false
            AND p.fecha >= :fechaDesde
            AND (
                p.fecha > :hoy
                OR (
                    p.fecha = :hoy
                    AND p.horaInicio > cast(:horaActual as LocalTime)
                )
            )
            AND (
                :ciudadId IS NULL
                OR c.id = :ciudadId
            )
            AND (
                :modalidad IS NULL
                OR p.modalidad = :modalidad
            )
            """
    )
    Page<PartidoAbierto> listar(

        @Param("estados")
        Collection<EstadoPartido> estados,

        @Param("fechaDesde")
        LocalDate fechaDesde,

        @Param("hoy")
        LocalDate hoy,

        @Param("horaActual")
        String horaActual,

        @Param("ciudadId")
        Long ciudadId,

        @Param("modalidad")
        ModalidadPartido modalidad,

        Pageable pageable
    );

    @Query(value = """
        SELECT pp.partido_id, COUNT(*)
        FROM partido_participantes pp
        WHERE pp.partido_id IN (:ids)
        AND pp.estado = 'ACEPTADO'
        GROUP BY pp.partido_id
        """, nativeQuery = true)
    List<Object[]> contarAceptados(

        @Param("ids")
        Collection<Long> ids
    );
}
