package com.canchasya.api.service;

import com.canchasya.api.repository.PartidoAbiertoRepository;
import com.canchasya.api.repository.PartidoParticipanteRepository;
import com.canchasya.api.repository.PartidoEventoRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;

import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

final class PartidoJpaTestSupport14B1 implements AutoCloseable {

    static final String BASE = "sf_etapa14a2_test";

    static final String URL =
        "jdbc:mysql://127.0.0.1:3307/"
        + BASE
        + "?sslMode=DISABLED";

    final DriverManagerDataSource dataSource;

    final LocalContainerEntityManagerFactoryBean factoryBean;

    final EntityManagerFactory entityManagerFactory;

    final EntityManager entityManager;

    final JpaTransactionManager transactionManager;

    final TransactionTemplate transactionTemplate;

    final PartidoAbiertoRepository partidos;

    final PartidoParticipanteRepository participantes;

    final PartidoEventoRepository eventos;

    PartidoJpaTestSupport14B1() throws SQLException {

        if (!"true".equals(
                System.getProperty("sf.partidos.jpa.test"))) {

            throw new IllegalStateException(
                "Pruebas JPA de partidos no habilitadas."
            );
        }

        String usuario = System.getenv("SF14_JPA_USER");
        String password = System.getenv("SF14_JPA_PASSWORD");

        if (usuario == null ||
            !usuario.matches("sf14jpa_[a-f0-9]{12}")) {

            throw new IllegalStateException(
                "Usuario temporal de pruebas obligatorio."
            );
        }

        if (password == null || password.isBlank()) {

            throw new IllegalStateException(
                "Falta credencial temporal de pruebas."
            );
        }

        dataSource = new DriverManagerDataSource();

        dataSource.setDriverClassName(
            "com.mysql.cj.jdbc.Driver"
        );

        dataSource.setUrl(URL);
        dataSource.setUsername(usuario);
        dataSource.setPassword(password);

        // Comprobar aislamiento ANTES de iniciar Hibernate.

        try (Connection connection =
                 dataSource.getConnection()) {

            verificarConexion(connection, usuario);
            verificarAccesoDenegado(connection);
        }

        factoryBean =
            new LocalContainerEntityManagerFactoryBean();

        factoryBean.setDataSource(dataSource);

        factoryBean.setPackagesToScan(
            "com.canchasya.api.model"
        );

        factoryBean.setPersistenceUnitName(
            "partidos-etapa14-test"
        );

        HibernateJpaVendorAdapter adapter =
            new HibernateJpaVendorAdapter();

        adapter.setGenerateDdl(false);
        adapter.setShowSql(false);

        factoryBean.setJpaVendorAdapter(adapter);

        Map<String, Object> propiedades =
            new HashMap<>();

        propiedades.put(
            "hibernate.hbm2ddl.auto",
            "none"
        );

        propiedades.put(
            "jakarta.persistence.schema-generation.database.action",
            "none"
        );

        propiedades.put(
            "jakarta.persistence.schema-generation.scripts.action",
            "none"
        );

        propiedades.put(
            "hibernate.dialect",
            "org.hibernate.dialect.MySQLDialect"
        );

        propiedades.put(
            "hibernate.jdbc.time_zone",
            "UTC"
        );

        propiedades.put(
            "hibernate.show_sql",
            "false"
        );

        factoryBean.setJpaPropertyMap(propiedades);

        try {

            factoryBean.afterPropertiesSet();

            entityManagerFactory =
                Objects.requireNonNull(
                    factoryBean.getObject()
                );

            entityManager =
                SharedEntityManagerCreator
                    .createSharedEntityManager(
                        entityManagerFactory
                    );

            transactionManager =
                new JpaTransactionManager(
                    entityManagerFactory
                );

            transactionManager.afterPropertiesSet();

            transactionTemplate =
                new TransactionTemplate(
                    transactionManager
                );

            JpaRepositoryFactory repositoryFactory =
                new JpaRepositoryFactory(entityManager);

            partidos = repositoryFactory.getRepository(
                PartidoAbiertoRepository.class
            );

            participantes = repositoryFactory.getRepository(
                PartidoParticipanteRepository.class
            );

            eventos = repositoryFactory.getRepository(
                PartidoEventoRepository.class
            );

        } catch (RuntimeException | Error error) {

            factoryBean.destroy();

            throw error;
        }
    }

    static void verificarConexion(
        Connection connection,
        String usuario
    ) throws SQLException {

        try (
            Statement statement =
                connection.createStatement();

            ResultSet rs = statement.executeQuery(
                "SELECT DATABASE(), CURRENT_USER(), "
                + "@@port, @@datadir"
            )
        ) {

            assertTrue(rs.next());

            assertEquals(BASE, rs.getString(1));

            assertEquals(
                usuario + "@localhost",
                rs.getString(2)
            );

            assertEquals(3307, rs.getInt(3));

            String directorio =
                rs.getString(4)
                    .replace('\\', '/')
                    .replaceAll("/+$", "");

            assertEquals(
                "C:/SomosFutbolLocalDBNueva/data",
                directorio
            );
        }
    }

    static void verificarAccesoDenegado(
        Connection connection
    ) throws SQLException {

        for (String consulta : new String[] {
            "SELECT 1 FROM canchasya.users LIMIT 1",
            "SELECT 1 FROM mysql.global_priv LIMIT 1"
        }) {

            SQLException error = assertThrows(
                SQLException.class,
                () -> {

                    try (
                        Statement statement =
                            connection.createStatement();

                        ResultSet rs =
                            statement.executeQuery(consulta)
                    ) {

                        rs.next();
                    }
                }
            );

            assertTrue(
                error.getErrorCode() == 1044 ||
                error.getErrorCode() == 1142,
                "Se esperaba acceso denegado."
            );
        }
    }

    @Override
    public void close() {

        factoryBean.destroy();
    }
}
