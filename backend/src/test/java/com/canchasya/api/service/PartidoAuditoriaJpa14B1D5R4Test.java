package com.canchasya.api.service;

import com.canchasya.api.model.*;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(
    named = "sf.partidos.jpa.test",
    matches = "true"
)
class PartidoAuditoriaJpa14B1D5R4Test {

    private static PartidoJpaTestSupport14B1 soporte;

    private record Auditoria(
        LocalDateTime creado,
        LocalDateTime actualizado
    ) {}

    @BeforeAll
    static void iniciar() throws Exception {

        soporte = new PartidoJpaTestSupport14B1();

        System.out.println(
            "AUDITORIA_ZONA_JVM | "
            + ZoneId.systemDefault()
        );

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

        verificarTablasVacias();
    }

    private LocalDateTime utcAhora() {

        return LocalDateTime.now(
            ZoneOffset.UTC
        );
    }

    private Long referenciaId(
        String tabla,
        int indice
    ) {

        if (!tabla.equals("users")
            && !tabla.equals("ciudades")) {

            throw new IllegalArgumentException(
                "Tabla de referencia no autorizada."
            );
        }

        List<?> ids =
            soporte.entityManager
                .createNativeQuery(
                    "SELECT id FROM "
                    + tabla
                    + " ORDER BY id"
                )
                .setMaxResults(3)
                .getResultList();

        assertTrue(
            ids.size() > indice,
            "Datos de referencia insuficientes."
        );

        return ((Number) ids.get(indice)).longValue();
    }

    private User usuario(int indice) {

        return soporte.entityManager.getReference(
            User.class,
            referenciaId("users", indice)
        );
    }

    private PartidoAbierto crearPartido() {

        PartidoAbierto partido =
            new PartidoAbierto();

        partido.setOrganizador(
            usuario(0)
        );

        partido.setCiudad(
            soporte.entityManager.getReference(
                Ciudad.class,
                referenciaId("ciudades", 0)
            )
        );

        partido.setTitulo(
            "TEST14AUD-" + UUID.randomUUID()
        );

        partido.setModalidad(
            ModalidadPartido.FUTBOL_5
        );

        partido.setFecha(
            LocalDate.of(2099, 9, 15)
        );

        partido.setHoraInicio(
            LocalTime.of(20, 0)
        );

        partido.setHoraFin(
            LocalTime.of(21, 0)
        );

        partido.setUbicacion(
            "Ubicacion sintetica AUDITORIA14"
        );

        partido.setCuposTotales(10);

        return soporte.partidos
            .saveAndFlush(partido);
    }

    private PartidoParticipante crearParticipante(
        PartidoAbierto partido
    ) {

        PartidoParticipante participante =
            new PartidoParticipante();

        participante.setPartido(partido);

        participante.setUsuario(
            usuario(1)
        );

        participante.setEstado(
            EstadoParticipante.PENDIENTE
        );

        return soporte.participantes
            .saveAndFlush(participante);
    }

    private PartidoEvento crearEvento(
        PartidoAbierto partido
    ) {

        PartidoEvento evento =
            new PartidoEvento();

        evento.setPartido(partido);

        evento.setActor(
            usuario(0)
        );

        evento.setUsuarioAfectado(
            usuario(1)
        );

        evento.setTipoEvento(
            TipoEventoPartido.SOLICITUD_ENVIADA
        );

        evento.setDetalle(
            "Evento sintetico AUDITORIA14"
        );

        return soporte.eventos
            .saveAndFlush(evento);
    }

    private LocalDateTime parsearFechaSql(
        Object valor
    ) {

        assertNotNull(valor);

        return LocalDateTime.parse(
            valor.toString().replace(' ', 'T')
        );
    }

    private Auditoria leerAuditoria(
        String tabla,
        Long id
    ) {

        if (!tabla.equals("partidos_abiertos")
            && !tabla.equals("partido_participantes")) {

            throw new IllegalArgumentException(
                "Tabla de auditoria no autorizada."
            );
        }

        Object[] fila =
            (Object[]) soporte.entityManager
                .createNativeQuery(
                    "SELECT "
                    + "CAST(created_at AS CHAR), "
                    + "CAST(updated_at AS CHAR) "
                    + "FROM " + tabla
                    + " WHERE id = :id"
                )
                .setParameter("id", id)
                .getSingleResult();

        Auditoria auditoria =
            new Auditoria(
                parsearFechaSql(fila[0]),
                parsearFechaSql(fila[1])
            );

        System.out.printf(
            "AUDITORIA_ENTIDAD_SQL"
            + " | tabla: %s"
            + " | created_at: %s"
            + " | updated_at: %s%n",
            tabla,
            auditoria.creado(),
            auditoria.actualizado()
        );

        return auditoria;
    }

    private LocalDateTime leerFechaEvento(
        Long id
    ) {

        Object valor =
            soporte.entityManager
                .createNativeQuery(
                    """
                    SELECT CAST(created_at AS CHAR)
                    FROM partido_eventos
                    WHERE id = :id
                    """
                )
                .setParameter("id", id)
                .getSingleResult();

        LocalDateTime creado =
            parsearFechaSql(valor);

        System.out.printf(
            "AUDITORIA_EVENTO_SQL"
            + " | created_at: %s%n",
            creado
        );

        return creado;
    }

    private void verificarUtc(
        LocalDateTime valor,
        LocalDateTime antes,
        LocalDateTime despues,
        String campo
    ) {

        assertNotNull(valor);

        assertFalse(
            valor.isBefore(
                antes.minusSeconds(2)
            ),
            campo + " anterior al UTC esperado."
        );

        assertFalse(
            valor.isAfter(
                despues.plusSeconds(2)
            ),
            campo + " posterior al UTC esperado."
        );
    }

    private void esperarCambioDeSegundo() {

        try {

            Thread.sleep(1200);

        } catch (InterruptedException error) {

            Thread.currentThread().interrupt();

            throw new AssertionError(
                "Espera temporal interrumpida.",
                error
            );
        }
    }

    private PartidoParticipante actualizarParticipante(
        Long id
    ) {

        soporte.entityManager.clear();

        PartidoParticipante participante =
            soporte.participantes
                .findById(id)
                .orElseThrow();

        participante.setEstado(
            EstadoParticipante.ACEPTADO
        );

        participante.setPosicionPreferida(
            PosicionJugador.DELANTERO
        );

        return soporte.participantes
            .saveAndFlush(participante);
    }

    @Test
    void participanteCreadoConUtcReal() {

        enRollback(() -> {

            PartidoAbierto partido =
                crearPartido();

            LocalDateTime antes =
                utcAhora();

            Long id =
                crearParticipante(partido)
                    .getId();

            LocalDateTime despues =
                utcAhora();

            Auditoria auditoria =
                leerAuditoria(
                    "partido_participantes",
                    id
                );

            verificarUtc(
                auditoria.creado(),
                antes,
                despues,
                "participante.created_at"
            );

            verificarUtc(
                auditoria.actualizado(),
                antes,
                despues,
                "participante.updated_at"
            );

            assertEquals(
                auditoria.creado(),
                auditoria.actualizado()
            );

            soporte.entityManager.clear();

            PartidoParticipante recuperado =
                soporte.participantes
                    .findById(id)
                    .orElseThrow();

            assertEquals(
                auditoria.creado(),
                recuperado.getCreatedAt()
            );

            assertEquals(
                auditoria.actualizado(),
                recuperado.getUpdatedAt()
            );
        });
    }

    @Test
    void participanteActualizadoConUtcReal() {

        enRollback(() -> {

            Long id = crearParticipante(
                crearPartido()
            ).getId();

            esperarCambioDeSegundo();

            LocalDateTime antes =
                utcAhora();

            actualizarParticipante(id);

            LocalDateTime despues =
                utcAhora();

            Auditoria auditoria =
                leerAuditoria(
                    "partido_participantes",
                    id
                );

            verificarUtc(
                auditoria.actualizado(),
                antes,
                despues,
                "participante.updated_at"
            );

            soporte.entityManager.clear();

            PartidoParticipante recuperado =
                soporte.participantes
                    .findById(id)
                    .orElseThrow();

            assertEquals(
                EstadoParticipante.ACEPTADO,
                recuperado.getEstado()
            );

            assertEquals(
                PosicionJugador.DELANTERO,
                recuperado.getPosicionPreferida()
            );

            assertEquals(
                auditoria.actualizado(),
                recuperado.getUpdatedAt()
            );
        });
    }

    @Test
    void participanteConservaFechaDeCreacion() {

        enRollback(() -> {

            Long id = crearParticipante(
                crearPartido()
            ).getId();

            Auditoria inicial =
                leerAuditoria(
                    "partido_participantes",
                    id
                );

            esperarCambioDeSegundo();

            actualizarParticipante(id);

            Auditoria finalSql =
                leerAuditoria(
                    "partido_participantes",
                    id
                );

            assertEquals(
                inicial.creado(),
                finalSql.creado(),
                "La fecha de creacion fue modificada."
            );
        });
    }

    @Test
    void participanteIncrementaFechaDeActualizacion() {

        enRollback(() -> {

            Long id = crearParticipante(
                crearPartido()
            ).getId();

            Auditoria inicial =
                leerAuditoria(
                    "partido_participantes",
                    id
                );

            esperarCambioDeSegundo();

            actualizarParticipante(id);

            Auditoria finalSql =
                leerAuditoria(
                    "partido_participantes",
                    id
                );

            assertTrue(
                finalSql.actualizado().isAfter(
                    inicial.actualizado()
                ),
                "updated_at debe avanzar."
            );

            assertEquals(
                inicial.creado(),
                finalSql.creado()
            );
        });
    }

    @Test
    void eventoCreadoConUtcReal() {

        enRollback(() -> {

            PartidoAbierto partido =
                crearPartido();

            LocalDateTime antes =
                utcAhora();

            Long id =
                crearEvento(partido).getId();

            LocalDateTime despues =
                utcAhora();

            LocalDateTime creado =
                leerFechaEvento(id);

            verificarUtc(
                creado,
                antes,
                despues,
                "evento.created_at"
            );

            soporte.entityManager.clear();

            PartidoEvento recuperado =
                soporte.eventos
                    .findById(id)
                    .orElseThrow();

            assertEquals(
                creado,
                recuperado.getCreatedAt()
            );
        });
    }

    @Test
    void eventoConservaAuditoriaInmutable() {

        enRollback(() -> {

            Long id = crearEvento(
                crearPartido()
            ).getId();

            LocalDateTime original =
                leerFechaEvento(id);

            soporte.entityManager.clear();

            PartidoEvento evento =
                soporte.eventos
                    .findById(id)
                    .orElseThrow();

            evento.setCreatedAt(
                original.minusDays(1)
            );

            evento.setDetalle(
                "Intento de modificacion"
            );

            evento.setTipoEvento(
                TipoEventoPartido.PARTIDO_CANCELADO
            );

            soporte.entityManager.flush();

            soporte.entityManager.clear();

            PartidoEvento recuperado =
                soporte.eventos
                    .findById(id)
                    .orElseThrow();

            assertEquals(
                original,
                leerFechaEvento(id)
            );

            assertEquals(
                original,
                recuperado.getCreatedAt()
            );

            assertEquals(
                "Evento sintetico AUDITORIA14",
                recuperado.getDetalle()
            );

            assertEquals(
                TipoEventoPartido.SOLICITUD_ENVIADA,
                recuperado.getTipoEvento()
            );
        });
    }

    @Test
    void partidoIncrementaFechaDeActualizacion() {

        enRollback(() -> {

            Long id = crearPartido().getId();

            Auditoria inicial =
                leerAuditoria(
                    "partidos_abiertos",
                    id
                );

            esperarCambioDeSegundo();

            soporte.entityManager.clear();

            PartidoAbierto partido =
                soporte.partidos
                    .findById(id)
                    .orElseThrow();

            LocalDateTime antes =
                utcAhora();

            partido.setHoraInicio(
                LocalTime.of(21, 0)
            );

            partido.setHoraFin(
                LocalTime.of(22, 0)
            );

            soporte.partidos
                .saveAndFlush(partido);

            LocalDateTime despues =
                utcAhora();

            Auditoria finalSql =
                leerAuditoria(
                    "partidos_abiertos",
                    id
                );

            assertEquals(
                inicial.creado(),
                finalSql.creado()
            );

            assertTrue(
                finalSql.actualizado().isAfter(
                    inicial.actualizado()
                )
            );

            verificarUtc(
                finalSql.actualizado(),
                antes,
                despues,
                "partido.updated_at"
            );

            soporte.entityManager.clear();

            PartidoAbierto recuperado =
                soporte.partidos
                    .findById(id)
                    .orElseThrow();

            assertEquals(
                finalSql.actualizado(),
                recuperado.getUpdatedAt()
            );

            assertEquals(
                LocalTime.of(21, 0),
                recuperado.getHoraInicio()
            );

            assertEquals(
                LocalTime.of(22, 0),
                recuperado.getHoraFin()
            );

            assertEquals(
                1L,
                recuperado.getVersion().longValue()
            );
        });
    }

    @Test
    void auditoriasDeLasTresEntidadesSonCoherentes() {

        enRollback(() -> {

            LocalDateTime antes =
                utcAhora();

            PartidoAbierto partido =
                crearPartido();

            Long participanteId =
                crearParticipante(partido)
                    .getId();

            Long eventoId =
                crearEvento(partido).getId();

            LocalDateTime despues =
                utcAhora();

            Auditoria auditoriaPartido =
                leerAuditoria(
                    "partidos_abiertos",
                    partido.getId()
                );

            Auditoria auditoriaParticipante =
                leerAuditoria(
                    "partido_participantes",
                    participanteId
                );

            LocalDateTime auditoriaEvento =
                leerFechaEvento(eventoId);

            verificarUtc(
                auditoriaPartido.creado(),
                antes,
                despues,
                "partido.created_at"
            );

            verificarUtc(
                auditoriaPartido.actualizado(),
                antes,
                despues,
                "partido.updated_at"
            );

            verificarUtc(
                auditoriaParticipante.creado(),
                antes,
                despues,
                "participante.created_at"
            );

            verificarUtc(
                auditoriaParticipante.actualizado(),
                antes,
                despues,
                "participante.updated_at"
            );

            verificarUtc(
                auditoriaEvento,
                antes,
                despues,
                "evento.created_at"
            );

            assertFalse(
                auditoriaParticipante.creado()
                    .isBefore(
                        auditoriaPartido.creado()
                    )
            );

            assertFalse(
                auditoriaEvento.isBefore(
                    auditoriaParticipante.creado()
                )
            );

            System.out.printf(
                "AUDITORIA_COHERENTE_SQL"
                + " | partido: %s"
                + " | participante: %s"
                + " | evento: %s%n",
                auditoriaPartido.creado(),
                auditoriaParticipante.creado(),
                auditoriaEvento
            );
        });
    }
}
