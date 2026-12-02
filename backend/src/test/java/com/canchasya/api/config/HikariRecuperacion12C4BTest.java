package com.canchasya.api.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

class HikariRecuperacion12C4BTest {

    private HikariDataSource crearPool(AtomicBoolean disponible)
            throws SQLException {

        DataSource origen = mock(DataSource.class);

        when(origen.getConnection()).thenAnswer(invocacion -> {
            if (!disponible.get()) {
                throw new SQLException("Falla JDBC simulada 12C4B");
            }

            Connection fisica = mock(Connection.class);

            when(fisica.isValid(anyInt())).thenReturn(true);
            when(fisica.getAutoCommit()).thenReturn(true);
            when(fisica.getTransactionIsolation())
                    .thenReturn(Connection.TRANSACTION_READ_COMMITTED);

            return fisica;
        });

        HikariConfig configuracion = new HikariConfig();
        configuracion.setPoolName("SomosFutbol-Test-12C4B");
        configuracion.setDataSource(origen);
        configuracion.setMaximumPoolSize(1);
        configuracion.setMinimumIdle(0);
        configuracion.setConnectionTimeout(2000);
        configuracion.setValidationTimeout(1000);
        configuracion.setInitializationFailTimeout(-1);

        return new HikariDataSource(configuracion);
    }

    @Test
    void recuperaConexionCuandoBaseVuelveADisponibilidad()
            throws Exception {

        AtomicBoolean disponible = new AtomicBoolean(false);

        try (HikariDataSource pool = crearPool(disponible)) {

            assertThrows(SQLException.class, pool::getConnection);

            disponible.set(true);

            try (Connection conexion = pool.getConnection()) {
                assertTrue(conexion.isValid(1));
            }

            try (Connection conexion = pool.getConnection()) {
                assertTrue(conexion.isValid(1));
            }
        }
    }

    @Test
    void recuperaPoolLuegoDePerderConexionExistente()
            throws Exception {

        AtomicBoolean disponible = new AtomicBoolean(true);

        try (HikariDataSource pool = crearPool(disponible)) {

            try (Connection conexion = pool.getConnection()) {
                assertTrue(conexion.isValid(1));
            }

            disponible.set(false);

            // Descarta conexiones del pool de prueba solamente.
            pool.getHikariPoolMXBean().softEvictConnections();

            assertThrows(SQLException.class, pool::getConnection);

            disponible.set(true);

            try (Connection conexion = pool.getConnection()) {
                assertTrue(conexion.isValid(1));
            }
        }
    }
}
