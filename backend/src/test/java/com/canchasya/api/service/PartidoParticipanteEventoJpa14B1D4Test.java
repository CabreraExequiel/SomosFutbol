package com.canchasya.api.service;

import com.canchasya.api.model.*;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import org.springframework.data.domain.PageRequest;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(
    named = "sf.partidos.jpa.test",
    matches = "true"
)
class PartidoParticipanteEventoJpa14B1D4Test {

    private static PartidoJpaTestSupport14B1 soporte;

    @BeforeAll
    static void iniciar() throws Exception {

        soporte = new PartidoJpaTestSupport14B1();

        verificarTablasVacias();
    }

    @AfterAll
    static void cerrar() {

        if (soporte != null) {

            try {

                verificarTablasVacias();

            } finally {

                soporte.close();
            }
        }
    }

    private static void verificarTablasVacias() {

        soporte.transactionTemplate.executeWithoutResult(
            status -> {

                assertEquals(
                    0L,
                    soporte.partidos.count()
                );

                assertEquals(
                    0L,
                    soporte.participantes.count()
                );

                assertEquals(
                    0L,
                    soporte.eventos.count()
                );
            }
        );
    }

    private void enRollback(Runnable prueba) {

        soporte.transactionTemplate.executeWithoutResult(
            status -> {

                try {

                    prueba.run();

                } finally {

                    status.setRollbackOnly();
                }
            }
        );
    }

    private Long ciudadId() {

        Object resultado =
            soporte.entityManager.createNativeQuery(
                "SELECT MIN(id) FROM ciudades"
            ).getSingleResult();

        assertNotNull(resultado);

        return ((Number) resultado).longValue();
    }

    private User usuario(int indice) {

        List<?> ids =
            soporte.entityManager.createNativeQuery(
                "SELECT id FROM users ORDER BY id"
            ).setMaxResults(10).getResultList();

        assertTrue(
            ids.size() > indice,
            "No hay suficientes usuarios de referencia."
        );

        Long id =
            ((Number) ids.get(indice)).longValue();

        return soporte.entityManager.getReference(
            User.class,
            id
        );
    }

    private PartidoAbierto crearPartido() {

        PartidoAbierto partido =
            new PartidoAbierto();

        partido.setOrganizador(usuario(0));

        partido.setCiudad(
            soporte.entityManager.getReference(
                Ciudad.class,
                ciudadId()
            )
        );

        partido.setTitulo(
            "TEST14D4-" + UUID.randomUUID()
        );

        partido.setModalidad(
            ModalidadPartido.FUTBOL_5
        );

        partido.setFecha(
            LocalDate.of(2099, 7, 20)
        );

        partido.setHoraInicio(
            LocalTime.of(18, 0)
        );

        partido.setHoraFin(
            LocalTime.of(19, 0)
        );

        partido.setUbicacion(
            "Ubicacion sintetica TEST14D4"
        );

        partido.setCuposTotales(10);

        return soporte.partidos.saveAndFlush(
            partido
        );
    }

    private PartidoParticipante nuevoParticipante(
        PartidoAbierto partido,
        int indiceUsuario
    ) {

        PartidoParticipante participante =
            new PartidoParticipante();

        participante.setPartido(partido);

        participante.setUsuario(
            usuario(indiceUsuario)
        );

        return participante;
    }

    private PartidoParticipante guardarParticipante(
        PartidoParticipante participante
    ) {

        Long id = soporte.participantes
            .saveAndFlush(participante)
            .getId();

        assertNotNull(id);

        soporte.entityManager.clear();

        return soporte.participantes
            .findById(id)
            .orElseThrow();
    }

    private PartidoEvento nuevoEvento(
        PartidoAbierto partido,
        TipoEventoPartido tipo
    ) {

        PartidoEvento evento = new PartidoEvento();

        evento.setPartido(partido);
        evento.setTipoEvento(tipo);

        evento.setDetalle(
            "Evento sintetico ETAPA 14"
        );

        return evento;
    }

    private PartidoEvento guardarEvento(
        PartidoEvento evento
    ) {

        Long id = soporte.eventos
            .saveAndFlush(evento)
            .getId();

        assertNotNull(id);

        soporte.entityManager.clear();

        return soporte.eventos
            .findById(id)
            .orElseThrow();
    }

    @Test
    void creaParticipantePendiente() {

        enRollback(() -> {

            PartidoAbierto partido =
                crearPartido();

            PartidoParticipante participante =
                guardarParticipante(
                    nuevoParticipante(partido, 1)
                );

            assertEquals(
                EstadoParticipante.PENDIENTE,
                participante.getEstado()
            );

            assertNotNull(
                participante.getCreatedAt()
            );

            assertNotNull(
                participante.getUpdatedAt()
            );

            assertEquals(
                participante.getCreatedAt(),
                participante.getUpdatedAt()
            );
        });
    }

    @Test
    void recuperaRelacionesDeParticipante() {

        enRollback(() -> {

            PartidoAbierto partido =
                crearPartido();

            Long partidoId = partido.getId();

            Long usuarioId = usuario(1).getId();

            PartidoParticipante participante =
                guardarParticipante(
                    nuevoParticipante(partido, 1)
                );

            assertEquals(
                partidoId,
                participante.getPartido().getId()
            );

            assertEquals(
                usuarioId,
                participante.getUsuario().getId()
            );

            assertTrue(
                soporte.participantes
                    .existsByPartido_IdAndUsuario_Id(
                        partidoId,
                        usuarioId
                    )
            );

            assertEquals(
                participante.getId(),
                soporte.participantes
                    .findByPartido_IdAndUsuario_Id(
                        partidoId,
                        usuarioId
                    )
                    .orElseThrow()
                    .getId()
            );
        });
    }

    @Test
    void persisteTodosLosEstadosDeParticipacion() {

        enRollback(() -> {

            Long partidoId =
                crearPartido().getId();

            int indice = 1;

            for (EstadoParticipante estado :
                    EstadoParticipante.values()) {

                PartidoAbierto partido =
                    soporte.partidos
                        .findById(partidoId)
                        .orElseThrow();

                PartidoParticipante participante =
                    nuevoParticipante(
                        partido,
                        indice++
                    );

                participante.setEstado(estado);

                assertEquals(
                    estado,
                    guardarParticipante(
                        participante
                    ).getEstado()
                );

                assertEquals(
                    1L,
                    soporte.participantes
                        .countByPartido_IdAndEstado(
                            partidoId,
                            estado
                        )
                );
            }

            assertEquals(
                5L,
                soporte.participantes.count()
            );
        });
    }

    @Test
    void persisteTodasLasPosiciones() {

        enRollback(() -> {

            Long partidoId =
                crearPartido().getId();

            int indice = 1;

            for (PosicionJugador posicion :
                    PosicionJugador.values()) {

                PartidoAbierto partido =
                    soporte.partidos
                        .findById(partidoId)
                        .orElseThrow();

                PartidoParticipante participante =
                    nuevoParticipante(
                        partido,
                        indice++
                    );

                participante.setPosicionPreferida(
                    posicion
                );

                assertEquals(
                    posicion,
                    guardarParticipante(
                        participante
                    ).getPosicionPreferida()
                );
            }

            assertEquals(
                5L,
                soporte.participantes.count()
            );
        });
    }

    @Test
    void permitePosicionNoEspecificada() {

        enRollback(() -> {

            PartidoParticipante participante =
                nuevoParticipante(
                    crearPartido(),
                    1
                );

            participante.setPosicionPreferida(null);

            assertNull(
                guardarParticipante(
                    participante
                ).getPosicionPreferida()
            );
        });
    }

    @Test
    void actualizaEstadoYPosicion() {

        enRollback(() -> {

            PartidoParticipante participante =
                guardarParticipante(
                    nuevoParticipante(
                        crearPartido(),
                        1
                    )
                );

            LocalDateTime creacion =
                participante.getCreatedAt();

            LocalDateTime actualizacionAnterior =
                participante.getUpdatedAt();

            participante.setEstado(
                EstadoParticipante.ACEPTADO
            );

            participante.setPosicionPreferida(
                PosicionJugador.DELANTERO
            );

            PartidoParticipante actualizado =
                guardarParticipante(participante);

            assertEquals(
                EstadoParticipante.ACEPTADO,
                actualizado.getEstado()
            );

            assertEquals(
                PosicionJugador.DELANTERO,
                actualizado.getPosicionPreferida()
            );

            assertEquals(
                creacion,
                actualizado.getCreatedAt()
            );

            assertFalse(
                actualizado.getUpdatedAt()
                    .isBefore(actualizacionAnterior)
            );
        });
    }

    @Test
    void contabilizaSolamenteAceptados() {

        enRollback(() -> {

            PartidoAbierto partido =
                crearPartido();

            Long partidoId = partido.getId();

            for (int i = 1; i <= 4; i++) {

                PartidoParticipante participante =
                    nuevoParticipante(partido, i);

                if (i <= 2) {

                    participante.setEstado(
                        EstadoParticipante.ACEPTADO
                    );

                } else if (i == 3) {

                    participante.setEstado(
                        EstadoParticipante.PENDIENTE
                    );

                } else {

                    participante.setEstado(
                        EstadoParticipante.RETIRADO
                    );
                }

                soporte.participantes
                    .saveAndFlush(participante);
            }

            soporte.entityManager.clear();

            assertEquals(
                2L,
                soporte.participantes
                    .countByPartido_IdAndEstado(
                        partidoId,
                        EstadoParticipante.ACEPTADO
                    )
            );

            assertEquals(
                4L,
                soporte.participantes
                    .findByPartido_IdOrderByCreatedAtAscIdAsc(
                        partidoId,
                        PageRequest.of(0, 10)
                    )
                    .getTotalElements()
            );
        });
    }

    @Test
    void rechazaParticipanteDuplicado() {

        enRollback(() -> {

            PartidoAbierto partido =
                crearPartido();

            soporte.participantes.saveAndFlush(
                nuevoParticipante(partido, 1)
            );

            RuntimeException error = assertThrows(
                RuntimeException.class,
                () -> soporte.participantes
                    .saveAndFlush(
                        nuevoParticipante(partido, 1)
                    )
            );

            boolean duplicado = false;

            for (
                Throwable causa = error;
                causa != null;
                causa = causa.getCause()
            ) {

                if (causa instanceof SQLException sql
                    && sql.getErrorCode() == 1062
                    && sql.getMessage() != null
                    && sql.getMessage().contains(
                        "uk_partido_usuario"
                    )) {

                    duplicado = true;
                    break;
                }
            }

            assertTrue(
                duplicado,
                "Se esperaba la restriccion uk_partido_usuario."
            );
        });

        verificarTablasVacias();
    }

    @Test
    void creaEventoConActorYUsuarioAfectado() {

        enRollback(() -> {

            PartidoAbierto partido =
                crearPartido();

            Long partidoId = partido.getId();

            Long actorId = usuario(0).getId();

            Long afectadoId = usuario(1).getId();

            PartidoEvento evento =
                nuevoEvento(
                    partido,
                    TipoEventoPartido.PARTICIPANTE_ACEPTADO
                );

            evento.setActor(usuario(0));

            evento.setUsuarioAfectado(
                usuario(1)
            );

            PartidoEvento recuperado =
                guardarEvento(evento);

            assertEquals(
                partidoId,
                recuperado.getPartido().getId()
            );

            assertEquals(
                actorId,
                recuperado.getActor().getId()
            );

            assertEquals(
                afectadoId,
                recuperado
                    .getUsuarioAfectado()
                    .getId()
            );

            assertEquals(
                TipoEventoPartido.PARTICIPANTE_ACEPTADO,
                recuperado.getTipoEvento()
            );

            assertNotNull(
                recuperado.getCreatedAt()
            );

            assertEquals(
                "Evento sintetico ETAPA 14",
                recuperado.getDetalle()
            );
        });
    }

    @Test
    void permiteEventoSinActorNiUsuarioAfectado() {

        enRollback(() -> {

            PartidoEvento evento =
                nuevoEvento(
                    crearPartido(),
                    TipoEventoPartido.PARTIDO_COMPLETO
                );

            evento.setActor(null);
            evento.setUsuarioAfectado(null);
            evento.setDetalle(null);

            PartidoEvento recuperado =
                guardarEvento(evento);

            assertNull(recuperado.getActor());

            assertNull(
                recuperado.getUsuarioAfectado()
            );

            assertNull(recuperado.getDetalle());
        });
    }

    @Test
    void persisteTodosLosTiposDeEvento() {

        enRollback(() -> {

            Long partidoId =
                crearPartido().getId();

            for (TipoEventoPartido tipo :
                    TipoEventoPartido.values()) {

                PartidoAbierto partido =
                    soporte.partidos
                        .findById(partidoId)
                        .orElseThrow();

                PartidoEvento evento =
                    nuevoEvento(partido, tipo);

                assertEquals(
                    tipo,
                    guardarEvento(evento)
                        .getTipoEvento()
                );
            }

            assertEquals(
                12L,
                soporte.eventos
                    .countByPartido_Id(partidoId)
            );
        });
    }

    @Test
    void recuperaHistorialDeEventos() {

        enRollback(() -> {

            PartidoAbierto partido =
                crearPartido();

            Long partidoId = partido.getId();

            PartidoEvento primero =
                soporte.eventos.saveAndFlush(
                    nuevoEvento(
                        partido,
                        TipoEventoPartido.PARTIDO_CREADO
                    )
                );

            PartidoEvento segundo =
                soporte.eventos.saveAndFlush(
                    nuevoEvento(
                        partido,
                        TipoEventoPartido.PARTIDO_EDITADO
                    )
                );

            Long primeroId = primero.getId();

            Long segundoId = segundo.getId();

            soporte.entityManager.clear();

            var pagina =
                soporte.eventos
                    .findByPartido_IdOrderByCreatedAtDescIdDesc(
                        partidoId,
                        PageRequest.of(0, 10)
                    );

            assertEquals(
                2L,
                pagina.getTotalElements()
            );

            assertEquals(
                segundoId,
                pagina.getContent().get(0).getId()
            );

            assertEquals(
                primeroId,
                pagina.getContent().get(1).getId()
            );

            var filtrada =
                soporte.eventos
                    .findByPartido_IdAndTipoEventoOrderByCreatedAtDescIdDesc(
                        partidoId,
                        TipoEventoPartido.PARTIDO_CREADO,
                        PageRequest.of(0, 10)
                    );

            assertEquals(
                1L,
                filtrada.getTotalElements()
            );

            assertEquals(
                primeroId,
                filtrada.getContent().get(0).getId()
            );
        });
    }

    @Test
    void conservaCamposDeEventoNoActualizables() {

        enRollback(() -> {

            PartidoEvento evento =
                nuevoEvento(
                    crearPartido(),
                    TipoEventoPartido.PARTIDO_CREADO
                );

            evento.setActor(usuario(0));

            PartidoEvento recuperado =
                guardarEvento(evento);

            Long id = recuperado.getId();

            Long actorId =
                recuperado.getActor().getId();

            LocalDateTime creacion =
                recuperado.getCreatedAt();

            recuperado.setDetalle(
                "Intento de modificacion"
            );

            recuperado.setTipoEvento(
                TipoEventoPartido.PARTIDO_CANCELADO
            );

            recuperado.setActor(usuario(2));

            recuperado.setCreatedAt(
                creacion.minusDays(1)
            );

            soporte.entityManager.flush();

            soporte.entityManager.clear();

            PartidoEvento verificado =
                soporte.eventos
                    .findById(id)
                    .orElseThrow();

            assertEquals(
                "Evento sintetico ETAPA 14",
                verificado.getDetalle()
            );

            assertEquals(
                TipoEventoPartido.PARTIDO_CREADO,
                verificado.getTipoEvento()
            );

            assertEquals(
                actorId,
                verificado.getActor().getId()
            );

            assertEquals(
                creacion,
                verificado.getCreatedAt()
            );
        });
    }

    @Test
    void rollbackConjuntoNoDejaRegistros() {

        enRollback(() -> {

            PartidoAbierto partido =
                crearPartido();

            soporte.participantes.saveAndFlush(
                nuevoParticipante(partido, 1)
            );

            soporte.eventos.saveAndFlush(
                nuevoEvento(
                    partido,
                    TipoEventoPartido.SOLICITUD_ENVIADA
                )
            );

            soporte.entityManager.clear();

            assertEquals(
                1L,
                soporte.partidos.count()
            );

            assertEquals(
                1L,
                soporte.participantes.count()
            );

            assertEquals(
                1L,
                soporte.eventos.count()
            );
        });

        verificarTablasVacias();
    }
}
