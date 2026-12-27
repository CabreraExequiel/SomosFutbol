package com.canchasya.api.repository;

import com.canchasya.api.model.EstadoParticipante;
import com.canchasya.api.model.PartidoParticipante;
import java.time.LocalDate;
import java.time.LocalTime;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Se excluye al organizador antes de paginar, incluso si ocupa un cupo. */
public interface MisInscripcionesRepository extends Repository<PartidoParticipante, Long> {

    String DATOS = """
            select i from PartidoParticipante i
            join fetch i.partido p
            join fetch p.ciudad
            """;
    String TOTAL = "select count(i) from PartidoParticipante i join i.partido p ";
    String PROPIAS = """
            where i.usuario.id = :actor and p.organizador.id <> :actor
              and (:estado is null or i.estado = :estado)
            """;

    // Una solicitud deja de estar activa al inicio. Un aceptado sigue activo
    // hasta el final, aunque el estado del partido aun no se haya actualizado.
    String ACTIVA = """
            (
              p.estado not in (com.canchasya.api.model.EstadoPartido.CANCELADO,
                               com.canchasya.api.model.EstadoPartido.FINALIZADO)
              and (
                (i.estado = com.canchasya.api.model.EstadoParticipante.ACEPTADO
                 and (p.fecha > :hoy or (p.fecha = :hoy and p.horaFin > cast(:hora as LocalTime))))
                or
                (i.estado = com.canchasya.api.model.EstadoParticipante.PENDIENTE
                 and p.estado <> com.canchasya.api.model.EstadoPartido.EN_CURSO
                 and (p.fecha > :hoy or (p.fecha = :hoy and p.horaInicio > cast(:hora as LocalTime))))
              )
            )
            """;
    String RECIENTES = " order by p.fecha desc, p.horaInicio desc, i.id desc";
    String PROXIMAS = " order by p.fecha asc, p.horaInicio asc, i.id asc";

    @Query(value = DATOS + PROPIAS + RECIENTES, countQuery = TOTAL + PROPIAS)
    Page<PartidoParticipante> todas(@Param("actor") Long actor,
            @Param("estado") EstadoParticipante estado, Pageable pagina);

    @Query(value = DATOS + PROPIAS + " and " + ACTIVA + PROXIMAS,
           countQuery = TOTAL + PROPIAS + " and " + ACTIVA)
    Page<PartidoParticipante> activas(@Param("actor") Long actor,
            @Param("estado") EstadoParticipante estado,
            @Param("hoy") LocalDate hoy, @Param("hora") LocalTime hora, Pageable pagina);

    @Query(value = DATOS + PROPIAS + " and not " + ACTIVA + RECIENTES,
           countQuery = TOTAL + PROPIAS + " and not " + ACTIVA)
    Page<PartidoParticipante> historial(@Param("actor") Long actor,
            @Param("estado") EstadoParticipante estado,
            @Param("hoy") LocalDate hoy, @Param("hora") LocalTime hora, Pageable pagina);
}
