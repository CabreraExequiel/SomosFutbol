package com.canchasya.api.service;

import com.canchasya.api.model.*;
import com.canchasya.api.repository.PartidoAbiertoRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.OptimisticLockException;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(
    named = "sf.partidos.jpa.test",
    matches = "true"
)
class PartidoConcurrenciaJpa14B1D6Test {

    private static PartidoJpaTestSupport14B1 soporte;

    private record Fixture(
        Long id,
        String marcador
    ) {}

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

    private Long primerId(
        EntityManager em,
        String tabla
    ) {

        if (!tabla.equals("users")
            && !tabla.equals("ciudades")) {

            throw new IllegalArgumentException(
                "Tabla no autorizada."
            );
        }

        Object valor = em.createNativeQuery(
            "SELECT MIN(id) FROM " + tabla
        ).getSingleResult();

        assertNotNull(valor);

        return ((Number) valor).longValue();
    }

    private PartidoAbierto nuevoPartido(
        EntityManager em,
        String marcador
    ) {

        PartidoAbierto partido =
            new PartidoAbierto();

        partido.setOrganizador(
            em.getReference(
                User.class,
                primerId(em, "users")
            )
        );

        partido.setCiudad(
            em.getReference(
                Ciudad.class,
                primerId(em, "ciudades")
            )
        );

        partido.setTitulo(marcador);

        partido.setModalidad(
            ModalidadPartido.FUTBOL_5
        );

        partido.setFecha(
            LocalDate.of(2099, 10, 15)
        );

        partido.setHoraInicio(
            LocalTime.of(20, 0)
        );

        partido.setHoraFin(
            LocalTime.of(21, 0)
        );

        partido.setUbicacion(
            "Ubicacion sintetica CONCURRENCIA14"
        );

        partido.setDescripcion(marcador);

        partido.setCuposTotales(10);

        return partido;
    }

    private void cerrarConexion(
        EntityManager em
    ) {

        if (em == null || !em.isOpen()) {
            return;
        }

        try {

            if (em.getTransaction().isActive()) {

                em.getTransaction().rollback();
            }

        } finally {

            em.close();
        }
    }

    private Fixture crearFixtureConfirmado() {

        EntityManager em =
            soporte.entityManagerFactory
                .createEntityManager();

        try {

            em.getTransaction().begin();

            String marcador =
                "TEST14D6-" + UUID.randomUUID();

            PartidoAbierto partido =
                nuevoPartido(em, marcador);

            em.persist(partido);
            em.flush();

            Long id = partido.getId();

            assertNotNull(id);

            em.getTransaction().commit();

            System.out.println(
                "FIXTURE_CONFIRMADO | id=" + id
            );

            return new Fixture(
                id,
                marcador
            );

        } finally {

            cerrarConexion(em);
        }
    }

    private void eliminarFixture(
        Fixture fixture
    ) {

        EntityManager em =
            soporte.entityManagerFactory
                .createEntityManager();

        try {

            em.getTransaction().begin();

            int eliminados =
                em.createNativeQuery(
                    """
                    DELETE FROM partidos_abiertos
                    WHERE id = :id
                    AND titulo = :marcador
                    """
                )
                .setParameter(
                    "id",
                    fixture.id()
                )
                .setParameter(
                    "marcador",
                    fixture.marcador()
                )
                .executeUpdate();

            assertEquals(
                1,
                eliminados,
                "Debe eliminarse exclusivamente el fixture."
            );

            em.getTransaction().commit();

            System.out.println(
                "FIXTURE_ELIMINADO | id="
                + fixture.id()
            );

        } finally {

            cerrarConexion(em);
        }

        verificarTablasVacias();
    }

    private PartidoAbiertoRepository repositorio(
        EntityManager em
    ) {

        return new JpaRepositoryFactory(em)
            .getRepository(
                PartidoAbiertoRepository.class
            );
    }

    @Test
    void partidoComienzaConVersionCero() {

        soporte.transactionTemplate.executeWithoutResult(
            status -> {

                try {

                    PartidoAbierto partido =
                        nuevoPartido(
                            soporte.entityManager,
                            "TEST14D6-" + UUID.randomUUID()
                        );

                    soporte.partidos.saveAndFlush(
                        partido
                    );

                    Long id = partido.getId();

                    soporte.entityManager.clear();

                    PartidoAbierto recuperado =
                        soporte.partidos
                            .findById(id)
                            .orElseThrow();

                    assertNotNull(
                        recuperado.getVersion()
                    );

                    assertEquals(
                        0L,
                        recuperado.getVersion().longValue()
                    );

                } finally {

                    status.setRollbackOnly();
                }
            }
        );

        verificarTablasVacias();
    }

    @Test
    void incrementaVersionEnCadaActualizacion() {

        soporte.transactionTemplate.executeWithoutResult(
            status -> {

                try {

                    PartidoAbierto partido =
                        soporte.partidos.saveAndFlush(
                            nuevoPartido(
                                soporte.entityManager,
                                "TEST14D6-" + UUID.randomUUID()
                            )
                        );

                    Long id = partido.getId();

                    assertEquals(
                        0L,
                        partido.getVersion().longValue()
                    );

                    partido.setDescripcion(
                        "Primera actualizacion"
                    );

                    soporte.partidos.saveAndFlush(
                        partido
                    );

                    assertEquals(
                        1L,
                        partido.getVersion().longValue()
                    );

                    partido.setDescripcion(
                        "Segunda actualizacion"
                    );

                    soporte.partidos.saveAndFlush(
                        partido
                    );

                    soporte.entityManager.clear();

                    PartidoAbierto recuperado =
                        soporte.partidos
                            .findById(id)
                            .orElseThrow();

                    assertEquals(
                        2L,
                        recuperado.getVersion().longValue()
                    );

                    Number versionSql =
                        (Number) soporte.entityManager
                            .createNativeQuery(
                                """
                                SELECT version
                                FROM partidos_abiertos
                                WHERE id = :id
                                """
                            )
                            .setParameter("id", id)
                            .getSingleResult();

                    assertEquals(
                        2L,
                        versionSql.longValue()
                    );

                    System.out.println(
                        "VERSION_SQL_VERIFICADA | 0 -> 1 -> 2"
                    );

                } finally {

                    status.setRollbackOnly();
                }
            }
        );

        verificarTablasVacias();
    }

    @Test
    void rechazaActualizacionConVersionObsoleta() {

        Fixture fixture =
            crearFixtureConfirmado();

        EntityManager primera = null;
        EntityManager segunda = null;
        EntityManager verificacion = null;

        try {

            primera =
                soporte.entityManagerFactory
                    .createEntityManager();

            segunda =
                soporte.entityManagerFactory
                    .createEntityManager();

            primera.getTransaction().begin();
            segunda.getTransaction().begin();

            PartidoAbierto partidoA =
                primera.find(
                    PartidoAbierto.class,
                    fixture.id()
                );

            PartidoAbierto partidoB =
                segunda.find(
                    PartidoAbierto.class,
                    fixture.id()
                );

            assertEquals(
                0L,
                partidoA.getVersion().longValue()
            );

            assertEquals(
                0L,
                partidoB.getVersion().longValue()
            );

            partidoA.setDescripcion(
                "Actualizacion ganadora"
            );

            primera.flush();

            primera.getTransaction().commit();

            partidoB.setDescripcion(
                "Actualizacion obsoleta"
            );

            EntityManager conexionObsoleta =
                segunda;

            assertThrows(
                OptimisticLockException.class,
                conexionObsoleta::flush
            );

            if (segunda.getTransaction().isActive()) {

                segunda.getTransaction().rollback();
            }

            verificacion =
                soporte.entityManagerFactory
                    .createEntityManager();

            verificacion.getTransaction().begin();

            PartidoAbierto finalSql =
                verificacion.find(
                    PartidoAbierto.class,
                    fixture.id()
                );

            assertEquals(
                "Actualizacion ganadora",
                finalSql.getDescripcion()
            );

            assertEquals(
                1L,
                finalSql.getVersion().longValue()
            );

            verificacion.getTransaction().commit();

            System.out.println(
                "CONFLICTO_OPTIMISTA_VERIFICADO"
            );

        } finally {

            try {

                cerrarConexion(verificacion);

            } finally {

                try {

                    cerrarConexion(segunda);

                } finally {

                    try {

                        cerrarConexion(primera);

                    } finally {

                        eliminarFixture(fixture);
                    }
                }
            }
        }
    }

    private void verificarBloqueo(
        boolean confirmar
    ) throws Exception {

        Fixture fixture =
            crearFixtureConfirmado();

        EntityManager primera = null;

        ExecutorService executor =
            Executors.newSingleThreadExecutor();

        CountDownLatch segundoListo =
            new CountDownLatch(1);

        Future<String> futuro = null;

        try {

            primera =
                soporte.entityManagerFactory
                    .createEntityManager();

            primera.getTransaction().begin();

            PartidoAbierto bloqueado =
                repositorio(primera)
                    .findByIdForUpdate(
                        fixture.id()
                    )
                    .orElseThrow();

            bloqueado.setDescripcion(
                "Actualizacion bajo bloqueo"
            );

            primera.flush();

            futuro = executor.submit(() -> {

                EntityManager segunda =
                    soporte.entityManagerFactory
                        .createEntityManager();

                try {

                    segunda.getTransaction().begin();

                    segunda.createNativeQuery(
                        "SET SESSION innodb_lock_wait_timeout = 5"
                    ).executeUpdate();

                    segundoListo.countDown();

                    PartidoAbierto recuperado =
                        repositorio(segunda)
                            .findByIdForUpdate(
                                fixture.id()
                            )
                            .orElseThrow();

                    String descripcion =
                        recuperado.getDescripcion();

                    segunda.getTransaction().commit();

                    return descripcion;

                } finally {

                    cerrarConexion(segunda);
                }
            });

            assertTrue(
                segundoListo.await(
                    10,
                    TimeUnit.SECONDS
                ),
                "La segunda transaccion no inicio."
            );

            Future<String> segundaOperacion =
                futuro;

            assertThrows(
                TimeoutException.class,
                () -> segundaOperacion.get(
                    500,
                    TimeUnit.MILLISECONDS
                ),
                "La segunda transaccion no debio finalizar."
            );

            if (confirmar) {

                primera.getTransaction().commit();

            } else {

                primera.getTransaction().rollback();
            }

            String resultado =
                futuro.get(
                    10,
                    TimeUnit.SECONDS
                );

            String esperado =
                confirmar
                    ? "Actualizacion bajo bloqueo"
                    : fixture.marcador();

            assertEquals(
                esperado,
                resultado
            );

            System.out.println(
                "BLOQUEO_PESIMISTA_VERIFICADO | "
                + (confirmar ? "COMMIT" : "ROLLBACK")
            );

        } finally {

            try {

                cerrarConexion(primera);

            } finally {

                executor.shutdown();

                if (!executor.awaitTermination(
                    15,
                    TimeUnit.SECONDS
                )) {

                    executor.shutdownNow();

                    if (!executor.awaitTermination(
                        15,
                        TimeUnit.SECONDS
                    )) {

                        throw new IllegalStateException(
                            "Transaccion concurrente no finalizada."
                        );
                    }
                }

                eliminarFixture(fixture);
            }
        }
    }

    @Test
    void liberaBloqueoPesimistaDespuesDeCommit()
        throws Exception {

        verificarBloqueo(true);
    }

    @Test
    void liberaBloqueoPesimistaDespuesDeRollback()
        throws Exception {

        verificarBloqueo(false);
    }
}
