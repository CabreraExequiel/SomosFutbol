package com.canchasya.api.service;

import com.canchasya.api.model.*;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(
    named = "sf.partidos.jpa.test",
    matches = "true"
)
class PartidoHorariosJpa14B1D5R4Test {

    private static PartidoJpaTestSupport14B1 soporte;

    private static final LocalDate FECHA =
        LocalDate.of(2099, 8, 15);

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

        verificarTablasVacias();
    }

    private Long primerId(String tabla) {

        if (!tabla.equals("users")
            && !tabla.equals("ciudades")) {

            throw new IllegalArgumentException(
                "Tabla no autorizada."
            );
        }

        Object resultado =
            soporte.entityManager
                .createNativeQuery(
                    "SELECT MIN(id) FROM " + tabla
                )
                .getSingleResult();

        assertNotNull(resultado);

        return ((Number) resultado).longValue();
    }

    private PartidoAbierto nuevoPartido(
        LocalTime inicio,
        LocalTime fin
    ) {

        PartidoAbierto partido =
            new PartidoAbierto();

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
            "TEST14R4-" + UUID.randomUUID()
        );

        partido.setModalidad(
            ModalidadPartido.FUTBOL_5
        );

        partido.setFecha(FECHA);

        partido.setHoraInicio(inicio);
        partido.setHoraFin(fin);

        partido.setUbicacion(
            "Ubicacion sintetica TEST14R4"
        );

        partido.setCuposTotales(10);

        return partido;
    }

    private Object[] leerValoresSql(Long id) {

        return (Object[])
            soporte.entityManager
                .createNativeQuery(
                    """
                    SELECT
                        CAST(fecha AS CHAR),
                        CAST(hora_inicio AS CHAR),
                        CAST(hora_fin AS CHAR),
                        CAST(created_at AS CHAR),
                        CAST(updated_at AS CHAR)
                    FROM partidos_abiertos
                    WHERE id = :id
                    """
                )
                .setParameter("id", id)
                .getSingleResult();
    }

    private void verificarHorario(
        Long id,
        LocalTime inicioEsperado,
        LocalTime finEsperado
    ) {

        Object[] fila = leerValoresSql(id);

        LocalDate fechaSql =
            LocalDate.parse(
                fila[0].toString()
            );

        LocalTime inicioSql =
            LocalTime.parse(
                fila[1].toString()
            );

        LocalTime finSql =
            LocalTime.parse(
                fila[2].toString()
            );

        System.out.printf(
            "HORARIO_SQL | Java: %s - %s"
            + " | MariaDB: %s - %s%n",
            inicioEsperado,
            finEsperado,
            inicioSql,
            finSql
        );

        assertEquals(
            FECHA,
            fechaSql,
            "Fecha SQL incorrecta."
        );

        assertEquals(
            inicioEsperado,
            inicioSql,
            "Hora inicial desplazada en SQL."
        );

        assertEquals(
            finEsperado,
            finSql,
            "Hora final desplazada en SQL."
        );

        soporte.entityManager.clear();

        PartidoAbierto recuperado =
            soporte.partidos
                .findById(id)
                .orElseThrow();

        assertEquals(
            FECHA,
            recuperado.getFecha()
        );

        assertEquals(
            inicioEsperado,
            recuperado.getHoraInicio(),
            "Hora inicial recuperada incorrectamente."
        );

        assertEquals(
            finEsperado,
            recuperado.getHoraFin(),
            "Hora final recuperada incorrectamente."
        );
    }

    private void probarHorario(
        LocalTime inicio,
        LocalTime fin
    ) {

        enRollback(() -> {

            PartidoAbierto partido =
                soporte.partidos.saveAndFlush(
                    nuevoPartido(inicio, fin)
                );

            assertNotNull(partido.getId());

            verificarHorario(
                partido.getId(),
                inicio,
                fin
            );
        });
    }

    @Test
    void conservaHorario0000A0100() {

        probarHorario(
            LocalTime.of(0, 0),
            LocalTime.of(1, 0)
        );
    }

    @Test
    void conservaHorario0900A1000() {

        probarHorario(
            LocalTime.of(9, 0),
            LocalTime.of(10, 0)
        );
    }

    @Test
    void conservaHorario1700A1800() {

        probarHorario(
            LocalTime.of(17, 0),
            LocalTime.of(18, 0)
        );
    }

    @Test
    void conservaHorario1800A1900() {

        probarHorario(
            LocalTime.of(18, 0),
            LocalTime.of(19, 0)
        );
    }

    @Test
    void conservaHorario1900A2000() {

        probarHorario(
            LocalTime.of(19, 0),
            LocalTime.of(20, 0)
        );
    }

    @Test
    void conservaHorario2000A2100() {

        probarHorario(
            LocalTime.of(20, 0),
            LocalTime.of(21, 0)
        );
    }

    @Test
    void conservaHorario2100A2200() {

        probarHorario(
            LocalTime.of(21, 0),
            LocalTime.of(22, 0)
        );
    }

    @Test
    void conservaHorario2200A2300() {

        probarHorario(
            LocalTime.of(22, 0),
            LocalTime.of(23, 0)
        );
    }

    @Test
    void conservaHorario2300A235959() {

        probarHorario(
            LocalTime.of(23, 0),
            LocalTime.of(23, 59, 59)
        );
    }

    @Test
    void actualizaHorarioSinDesplazamiento() {

        enRollback(() -> {

            PartidoAbierto partido =
                soporte.partidos.saveAndFlush(
                    nuevoPartido(
                        LocalTime.of(18, 0),
                        LocalTime.of(19, 0)
                    )
                );

            Long id = partido.getId();

            verificarHorario(
                id,
                LocalTime.of(18, 0),
                LocalTime.of(19, 0)
            );

            PartidoAbierto actualizado =
                soporte.partidos
                    .findById(id)
                    .orElseThrow();

            actualizado.setHoraInicio(
                LocalTime.of(20, 0)
            );

            actualizado.setHoraFin(
                LocalTime.of(21, 0)
            );

            soporte.partidos.saveAndFlush(
                actualizado
            );

            verificarHorario(
                id,
                LocalTime.of(20, 0),
                LocalTime.of(21, 0)
            );

            PartidoAbierto recuperado =
                soporte.partidos
                    .findById(id)
                    .orElseThrow();

            assertEquals(
                1L,
                recuperado.getVersion().longValue()
            );
        });
    }

    @Test
    void rechazaHorarioInvertidoPorRestriccionSql() {

        enRollback(() -> {

            PartidoAbierto partido =
                nuevoPartido(
                    LocalTime.of(23, 0),
                    LocalTime.of(0, 0)
                );

            RuntimeException error =
                assertThrows(
                    RuntimeException.class,
                    () -> soporte.partidos
                        .saveAndFlush(partido)
                );

            boolean restriccionCorrecta = false;

            for (
                Throwable causa = error;
                causa != null;
                causa = causa.getCause()
            ) {

                if (causa instanceof SQLException sql
                    && sql.getErrorCode() == 4025
                    && sql.getMessage() != null
                    && sql.getMessage().contains(
                        "chk_partido_horario"
                    )) {

                    restriccionCorrecta = true;
                    break;
                }
            }

            assertTrue(
                restriccionCorrecta,
                "Se esperaba chk_partido_horario."
            );
        });
    }

    @Test
    void rollbackDeHorarioNoDejaRegistros() {

        Long id =
            soporte.transactionTemplate.execute(
                status -> {

                    try {

                        PartidoAbierto partido =
                            soporte.partidos
                                .saveAndFlush(
                                    nuevoPartido(
                                        LocalTime.of(20, 0),
                                        LocalTime.of(21, 0)
                                    )
                                );

                        Long partidoId =
                            partido.getId();

                        verificarHorario(
                            partidoId,
                            LocalTime.of(20, 0),
                            LocalTime.of(21, 0)
                        );

                        return partidoId;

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
            }
        );

        verificarTablasVacias();
    }

    private LocalDateTime fechaHoraSql(
        Object valor
    ) {

        assertNotNull(valor);

        return LocalDateTime.parse(
            valor.toString().replace(' ', 'T')
        );
    }

    private void verificarIntervaloUtc(
        LocalDateTime valor,
        LocalDateTime antes,
        LocalDateTime despues,
        String campo
    ) {

        assertFalse(
            valor.isBefore(
                antes.minusSeconds(2)
            ),
            campo + " anterior al intervalo UTC esperado."
        );

        assertFalse(
            valor.isAfter(
                despues.plusSeconds(2)
            ),
            campo + " posterior al intervalo UTC esperado."
        );
    }

    @Test
    void auditoriaAlmacenaUtcRealEnSql() {

        enRollback(() -> {

            LocalDateTime antes =
                LocalDateTime.now(ZoneOffset.UTC);

            PartidoAbierto partido =
                soporte.partidos.saveAndFlush(
                    nuevoPartido(
                        LocalTime.of(20, 0),
                        LocalTime.of(21, 0)
                    )
                );

            LocalDateTime despues =
                LocalDateTime.now(ZoneOffset.UTC);

            Long id = partido.getId();

            Object[] fila = leerValoresSql(id);

            LocalDateTime creado =
                fechaHoraSql(fila[3]);

            LocalDateTime actualizado =
                fechaHoraSql(fila[4]);

            System.out.printf(
                "AUDITORIA_SQL | UTC esperado: %s - %s"
                + " | created_at: %s"
                + " | updated_at: %s%n",
                antes,
                despues,
                creado,
                actualizado
            );

            verificarIntervaloUtc(
                creado,
                antes,
                despues,
                "created_at"
            );

            verificarIntervaloUtc(
                actualizado,
                antes,
                despues,
                "updated_at"
            );

            assertEquals(creado, actualizado);

            soporte.entityManager.clear();

            PartidoAbierto recuperado =
                soporte.partidos
                    .findById(id)
                    .orElseThrow();

            LocalDateTime antesActualizar =
                LocalDateTime.now(ZoneOffset.UTC);

            recuperado.setHoraInicio(
                LocalTime.of(21, 0)
            );

            recuperado.setHoraFin(
                LocalTime.of(22, 0)
            );

            soporte.partidos.saveAndFlush(
                recuperado
            );

            LocalDateTime despuesActualizar =
                LocalDateTime.now(ZoneOffset.UTC);

            Object[] filaActualizada =
                leerValoresSql(id);

            LocalDateTime creadoFinal =
                fechaHoraSql(filaActualizada[3]);

            LocalDateTime actualizadoFinal =
                fechaHoraSql(filaActualizada[4]);

            System.out.printf(
                "AUDITORIA_UPDATE_SQL"
                + " | UTC esperado: %s - %s"
                + " | created_at: %s"
                + " | updated_at: %s%n",
                antesActualizar,
                despuesActualizar,
                creadoFinal,
                actualizadoFinal
            );

            assertEquals(
                creado,
                creadoFinal,
                "created_at fue modificado."
            );

            verificarIntervaloUtc(
                actualizadoFinal,
                antesActualizar,
                despuesActualizar,
                "updated_at despues de actualizar"
            );

            assertFalse(
                actualizadoFinal.isBefore(actualizado)
            );

            verificarHorario(
                id,
                LocalTime.of(21, 0),
                LocalTime.of(22, 0)
            );
        });
    }
}
