package com.canchasya.api.service;

import com.canchasya.api.model.Ciudad;
import com.canchasya.api.model.EstadoPartido;
import com.canchasya.api.model.ModalidadPartido;
import com.canchasya.api.model.PartidoAbierto;
import com.canchasya.api.model.Reserva;
import com.canchasya.api.model.TipoInscripcionPartido;
import com.canchasya.api.model.User;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(
    named = "sf.partidos.jpa.test",
    matches = "true"
)
class PartidoAbiertoPersistencia14B1D3Test {

    private static PartidoJpaTestSupport14B1 soporte;

    @BeforeAll
    static void iniciar() throws Exception {

        soporte = new PartidoJpaTestSupport14B1();

        assertEquals(
            0L,
            soporte.transactionTemplate.<Long>execute(
                status -> soporte.partidos.count()
            ).longValue()
        );
    }

    @AfterAll
    static void cerrar() {

        if (soporte != null) {

            try {

                assertEquals(
                    0L,
                    soporte.transactionTemplate.<Long>execute(
                        status -> soporte.partidos.count()
                    ).longValue()
                );

            } finally {

                soporte.close();
            }
        }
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

    private Long primerId(String tabla) {

        if (!tabla.equals("users") &&
            !tabla.equals("ciudades") &&
            !tabla.equals("reservas")) {

            throw new IllegalArgumentException(
                "Tabla de referencia no autorizada."
            );
        }

        Object resultado =
            soporte.entityManager.createNativeQuery(
                "SELECT MIN(id) FROM " + tabla
            ).getSingleResult();

        assertNotNull(
            resultado,
            "No existen datos de referencia en " + tabla
        );

        return ((Number) resultado).longValue();
    }

    private PartidoAbierto nuevoPartido() {

        PartidoAbierto partido = new PartidoAbierto();

        partido.setOrganizador(
            soporte.entityManager.getReference(
                User.class,
                primerId("users")
            )
        );

        partido.setCiudad(
            soporte.entityManager.getReference(
                Ciudad.class,
                primerId("ciudades")
            )
        );

        partido.setTitulo(
            "TEST14-" + UUID.randomUUID()
        );

        partido.setDescripcion(
            "Partido de prueba JPA con rollback"
        );

        partido.setModalidad(
            ModalidadPartido.FUTBOL_5
        );

        partido.setFecha(
            LocalDate.of(2099, 6, 15)
        );

        partido.setHoraInicio(
            LocalTime.of(18, 0)
        );

        partido.setHoraFin(
            LocalTime.of(19, 0)
        );

        partido.setUbicacion(
            "Ubicacion sintetica ETAPA 14"
        );

        partido.setCuposTotales(10);

        return partido;
    }

    private PartidoAbierto guardarYRecargar(
        PartidoAbierto partido
    ) {

        PartidoAbierto guardado =
            soporte.partidos.saveAndFlush(partido);

        Long id = guardado.getId();

        assertNotNull(id);
        assertTrue(id > 0);

        soporte.entityManager.clear();

        return soporte.partidos
            .findById(id)
            .orElseThrow();
    }

    private void probarPersistencia(
        Consumer<PartidoAbierto> preparar,
        Consumer<PartidoAbierto> verificar
    ) {

        enRollback(() -> {

            PartidoAbierto partido = nuevoPartido();

            preparar.accept(partido);

            PartidoAbierto recuperado =
                guardarYRecargar(partido);

            verificar.accept(recuperado);
        });
    }

    @Test
    void permiteCrearPartidoExternoSinReserva() {

        probarPersistencia(
            partido -> {

                partido.setReserva(null);
                partido.setPrecioPorJugador(null);
            },
            recuperado -> {

                assertNotNull(recuperado.getId());
                assertNull(recuperado.getReserva());
                assertNull(
                    recuperado.getPrecioPorJugador()
                );
                assertEquals(
                    ModalidadPartido.FUTBOL_5,
                    recuperado.getModalidad()
                );
                assertEquals(
                    10,
                    recuperado.getCuposTotales()
                );
            }
        );
    }

    @Test
    void permitePersistirPartidoConReserva() {

        enRollback(() -> {

            Long reservaId = primerId("reservas");

            PartidoAbierto partido = nuevoPartido();

            partido.setReserva(
                soporte.entityManager.getReference(
                    Reserva.class,
                    reservaId
                )
            );

            PartidoAbierto recuperado =
                guardarYRecargar(partido);

            assertNotNull(recuperado.getReserva());

            assertEquals(
                reservaId,
                recuperado.getReserva().getId()
            );

            assertTrue(
                soporte.partidos.existsByReserva_Id(
                    reservaId
                )
            );

            assertEquals(
                recuperado.getId(),
                soporte.partidos
                    .findByReserva_Id(reservaId)
                    .orElseThrow()
                    .getId()
            );
        });
    }

    @Test
    void recuperaCamposYRelacionesDesdeMariaDb() {

        enRollback(() -> {

            PartidoAbierto partido = nuevoPartido();

            String titulo = partido.getTitulo();

            Long organizadorId =
                partido.getOrganizador().getId();

            Long ciudadId =
                partido.getCiudad().getId();

            PartidoAbierto recuperado =
                guardarYRecargar(partido);

            assertEquals(
                titulo,
                recuperado.getTitulo()
            );

            assertEquals(
                organizadorId,
                recuperado.getOrganizador().getId()
            );

            assertEquals(
                ciudadId,
                recuperado.getCiudad().getId()
            );

            assertEquals(
                LocalDate.of(2099, 6, 15),
                recuperado.getFecha()
            );

            assertEquals(
                LocalTime.of(18, 0),
                recuperado.getHoraInicio()
            );

            assertEquals(
                LocalTime.of(19, 0),
                recuperado.getHoraFin()
            );

            assertEquals(
                "Ubicacion sintetica ETAPA 14",
                recuperado.getUbicacion()
            );

            assertEquals(
                "Partido de prueba JPA con rollback",
                recuperado.getDescripcion()
            );
        });
    }

    @Test
    void conservaValoresPredeterminadosYAuditoria() {

        LocalDateTime antes =
            LocalDateTime.now(ZoneOffset.UTC)
                .minusSeconds(2);

        probarPersistencia(
            partido -> {},
            recuperado -> {

                assertEquals(
                    EstadoPartido.ABIERTO,
                    recuperado.getEstado()
                );

                assertEquals(
                    TipoInscripcionPartido.APROBACION,
                    recuperado.getTipoInscripcion()
                );

                assertEquals(
                    0L,
                    recuperado.getVersion()
                );

                assertNotNull(
                    recuperado.getCreatedAt()
                );

                assertNotNull(
                    recuperado.getUpdatedAt()
                );

                assertEquals(
                    recuperado.getCreatedAt(),
                    recuperado.getUpdatedAt()
                );

                assertFalse(
                    recuperado.getCreatedAt()
                        .isBefore(antes)
                );

                assertFalse(
                    recuperado.getCreatedAt()
                        .isAfter(
                            LocalDateTime
                                .now(ZoneOffset.UTC)
                                .plusSeconds(2)
                        )
                );
            }
        );
    }

    @Test
    void permitePersistirTodasLasModalidades() {

        enRollback(() -> {

            for (ModalidadPartido modalidad :
                    ModalidadPartido.values()) {

                PartidoAbierto partido = nuevoPartido();

                partido.setModalidad(modalidad);

                partido.setCuposTotales(
                    modalidad.getCuposMaximos()
                );

                PartidoAbierto recuperado =
                    guardarYRecargar(partido);

                assertEquals(
                    modalidad,
                    recuperado.getModalidad()
                );

                assertEquals(
                    modalidad.getCuposMaximos(),
                    recuperado.getCuposTotales()
                );
            }

            assertEquals(
                5L,
                soporte.partidos.count()
            );
        });
    }

    @Test
    void permitePersistirTodosLosEstados() {

        enRollback(() -> {

            for (EstadoPartido estado :
                    EstadoPartido.values()) {

                PartidoAbierto partido = nuevoPartido();

                partido.setEstado(estado);

                PartidoAbierto recuperado =
                    guardarYRecargar(partido);

                assertEquals(
                    estado,
                    recuperado.getEstado()
                );
            }

            assertEquals(
                5L,
                soporte.partidos.count()
            );
        });
    }

    @Test
    void permitePersistirAmbosTiposDeInscripcion() {

        enRollback(() -> {

            for (TipoInscripcionPartido tipo :
                    TipoInscripcionPartido.values()) {

                PartidoAbierto partido = nuevoPartido();

                partido.setTipoInscripcion(tipo);

                PartidoAbierto recuperado =
                    guardarYRecargar(partido);

                assertEquals(
                    tipo,
                    recuperado.getTipoInscripcion()
                );
            }

            assertEquals(
                2L,
                soporte.partidos.count()
            );
        });
    }

    @Test
    void conservaPrecioDecimalExacto() {

        BigDecimal precio =
            new BigDecimal("3500.75");

        probarPersistencia(
            partido -> partido.setPrecioPorJugador(
                precio
            ),
            recuperado -> assertEquals(
                precio,
                recuperado.getPrecioPorJugador()
            )
        );
    }

    @Test
    void actualizaCamposSinModificarFechaDeCreacion() {

        enRollback(() -> {

            PartidoAbierto recuperado =
                guardarYRecargar(nuevoPartido());

            LocalDateTime fechaCreacion =
                recuperado.getCreatedAt();

            LocalDateTime actualizacionAnterior =
                recuperado.getUpdatedAt();

            recuperado.setTitulo(
                "TEST14 - titulo actualizado"
            );

            recuperado.setDescripcion(
                "Descripcion actualizada"
            );

            recuperado.setPrecioPorJugador(
                new BigDecimal("4200.50")
            );

            recuperado.setTipoInscripcion(
                TipoInscripcionPartido.DIRECTA
            );

            PartidoAbierto actualizado =
                guardarYRecargar(recuperado);

            assertEquals(
                "TEST14 - titulo actualizado",
                actualizado.getTitulo()
            );

            assertEquals(
                "Descripcion actualizada",
                actualizado.getDescripcion()
            );

            assertEquals(
                new BigDecimal("4200.50"),
                actualizado.getPrecioPorJugador()
            );

            assertEquals(
                TipoInscripcionPartido.DIRECTA,
                actualizado.getTipoInscripcion()
            );

            assertEquals(
                fechaCreacion,
                actualizado.getCreatedAt()
            );

            assertFalse(
                actualizado.getUpdatedAt()
                    .isBefore(actualizacionAnterior)
            );

            assertEquals(
                1L,
                actualizado.getVersion()
            );
        });
    }

    @Test
    void rollbackNoDejaPartidosAlmacenados() {

        Long id =
            soporte.transactionTemplate.execute(
                status -> {

                    try {

                        PartidoAbierto partido =
                            guardarYRecargar(
                                nuevoPartido()
                            );

                        assertTrue(
                            soporte.partidos.existsById(
                                partido.getId()
                            )
                        );

                        return partido.getId();

                    } finally {

                        status.setRollbackOnly();
                    }
                }
            );

        assertNotNull(id);

        soporte.transactionTemplate.executeWithoutResult(
            status -> {

                assertFalse(
                    soporte.partidos.existsById(id)
                );

                assertEquals(
                    0L,
                    soporte.partidos.count()
                );
            }
        );
    }
}
