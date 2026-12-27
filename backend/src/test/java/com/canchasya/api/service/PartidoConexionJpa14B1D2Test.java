package com.canchasya.api.service;

import com.canchasya.api.model.PartidoAbierto;
import com.canchasya.api.model.PartidoParticipante;
import com.canchasya.api.model.PartidoEvento;
import com.canchasya.api.model.EstadoPartido;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import org.springframework.data.domain.PageRequest;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(
    named = "sf.partidos.jpa.test",
    matches = "true"
)
class PartidoConexionJpa14B1D2Test {

    private static PartidoJpaTestSupport14B1 soporte;

    @BeforeAll
    static void iniciar() throws Exception {

        soporte = new PartidoJpaTestSupport14B1();
    }

    @AfterAll
    static void cerrar() {

        if (soporte != null) {
            soporte.close();
        }
    }

    @Test
    void conexionExclusivaConBaseAislada()
            throws Exception {

        try (
            Connection connection =
                soporte.dataSource.getConnection()
        ) {

            PartidoJpaTestSupport14B1.verificarConexion(
                connection,
                System.getenv("SF14_JPA_USER")
            );
        }
    }

    @Test
    void usuarioSinAccesoALaBasePrincipal()
            throws Exception {

        try (
            Connection connection =
                soporte.dataSource.getConnection()
        ) {

            PartidoJpaTestSupport14B1
                .verificarAccesoDenegado(connection);
        }
    }

    @Test
    void hibernateReconoceLasTresEntidades() {

        var metamodel =
            soporte.entityManagerFactory.getMetamodel();

        assertNotNull(
            metamodel.entity(PartidoAbierto.class)
        );

        assertNotNull(
            metamodel.entity(PartidoParticipante.class)
        );

        assertNotNull(
            metamodel.entity(PartidoEvento.class)
        );
    }

    @Test
    void repositoriosPuedenConsultarLasTresTablas() {

        soporte.transactionTemplate.executeWithoutResult(
            status -> {

                try {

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

                } finally {

                    status.setRollbackOnly();
                }
            }
        );
    }

    @Test
    void consultaPaginadaDePartidosVaciosFunciona() {

        soporte.transactionTemplate.executeWithoutResult(
            status -> {

                try {

                    var pagina =
                        soporte.partidos.buscarPartidos(
                            List.of(
                                EstadoPartido.ABIERTO,
                                EstadoPartido.COMPLETO
                            ),
                            LocalDate.of(2026, 1, 1),
                            null,
                            null,
                            PageRequest.of(0, 10)
                        );

                    assertNotNull(pagina);

                    assertEquals(
                        0L,
                        pagina.getTotalElements()
                    );

                    assertTrue(pagina.isEmpty());

                } finally {

                    status.setRollbackOnly();
                }
            }
        );
    }

    @Test
    void tablasUtilizanMotorTransaccional()
            throws Exception {

        try (
            Connection connection =
                soporte.dataSource.getConnection();

            Statement statement =
                connection.createStatement();

            ResultSet rs = statement.executeQuery(
                """
                SELECT COUNT(*)
                FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME IN (
                    'partidos_abiertos',
                    'partido_participantes',
                    'partido_eventos'
                  )
                  AND ENGINE = 'InnoDB'
                """
            )
        ) {

            assertTrue(rs.next());

            assertEquals(3, rs.getInt(1));
        }
    }

    @Test
    void contextoNoGeneraEsquemaAutomaticamente() {

        var properties =
            soporte.entityManagerFactory.getProperties();

        assertEquals(
            "none",
            properties.get("hibernate.hbm2ddl.auto")
        );

        assertEquals(
            "none",
            properties.get(
                "jakarta.persistence.schema-generation.database.action"
            )
        );
    }
}
