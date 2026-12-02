package com.canchasya.api.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Time;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 12C4C3: integración SQL aislada de concurrencia y rollback.
 * IMPORTANTE: NO ejecuta ReservaService ni una petición HTTP real.
 * Prueba el patrón de transacción READ_COMMITTED + FOR UPDATE
 * sobre una base temporal propia, nunca sobre canchasya.
 *
 * Opt-in exclusivamente con -Dsf.12c4c3.mysql=true.
 * Conecta solamente a 127.0.0.1:3306 y borra únicamente la base
 * de prueba que esta misma clase creó con nombre aleatorio.
 */
@EnabledIfSystemProperty(named = "sf.12c4c3.mysql", matches = "true")
class ReservaConcurrenciaMysql12C4C3Test {

    private static final LocalDate FECHA = LocalDate.of(2027, 1, 15);
    private static final String PREFIJO = "sf12c4c3_";
    private static final String HOST_LOCAL = "jdbc:mysql://127.0.0.1:3306/";
    private static final String PARAMETROS =
            "?sslMode=DISABLED&connectTimeout=3000&socketTimeout=15000";

    private record Horario(LocalTime inicio, LocalTime fin) {}
    private record Resultado(boolean primeraConfirmada, boolean segundaConfirmada, int filas) {}

    private static Connection conectar(String esquema) throws SQLException {
        String usuario = System.getenv().getOrDefault("SF_12C4C3_MYSQL_USER", "root");
        String clave = System.getenv().getOrDefault("SF_12C4C3_MYSQL_PASSWORD", "");
        return DriverManager.getConnection(HOST_LOCAL + esquema + PARAMETROS, usuario, clave);
    }

    /** Aislamiento estricto: base única, sin copiar tablas ni datos de canchasya. */
    private static final class EsquemaTemporal implements AutoCloseable {
        private final String nombre;

        private EsquemaTemporal(String nombre) {
            this.nombre = nombre;
        }

        static EsquemaTemporal crear() throws SQLException {
            String nombre = PREFIJO + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            boolean creada = false;
            try (Connection admin = conectar(""); Statement sql = admin.createStatement()) {
                try {
                    sql.execute("CREATE DATABASE `" + nombre + "` CHARACTER SET utf8mb4");
                    creada = true;
                    System.out.println("12C4C3: esquema temporal creado: " + nombre);
                    sql.execute("CREATE TABLE `" + nombre + "`.users (" +
                            "id BIGINT NOT NULL PRIMARY KEY) ENGINE=InnoDB");
                    sql.execute("CREATE TABLE `" + nombre + "`.canchas (" +
                            "id BIGINT NOT NULL PRIMARY KEY, user_id BIGINT NOT NULL, " +
                            "FOREIGN KEY (user_id) REFERENCES `" + nombre + "`.users(id)) ENGINE=InnoDB");
                    sql.execute("CREATE TABLE `" + nombre + "`.reservas (" +
                            "id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, " +
                            "cancha_id BIGINT NOT NULL, fecha DATE NOT NULL, " +
                            "hora_inicio TIME NOT NULL, hora_fin TIME NOT NULL, " +
                            "estado VARCHAR(20) NOT NULL, " +
                            "FOREIGN KEY (cancha_id) REFERENCES `" + nombre + "`.canchas(id)) ENGINE=InnoDB");
                    sql.execute("INSERT INTO `" + nombre + "`.users(id) VALUES (20)");
                    sql.execute("INSERT INTO `" + nombre + "`.canchas(id,user_id) VALUES (10,20)");
                    return new EsquemaTemporal(nombre);
                } catch (SQLException error) {
                    if (creada) {
                        try {
                            sql.execute("DROP DATABASE `" + nombre + "`");
                        } catch (SQLException limpieza) {
                            error.addSuppressed(limpieza);
                        }
                    }
                    throw error;
                }
            }
        }

        Connection abrir() throws SQLException {
            Connection conexion = conectar(nombre);
            try (Statement sql = conexion.createStatement();
                 ResultSet resultado = sql.executeQuery("SELECT DATABASE()")) {
                if (!resultado.next() || !nombre.equals(resultado.getString(1))) {
                    conexion.close();
                    throw new SQLException("Conexión fuera del esquema aislado 12C4C3");
                }
            } catch (SQLException error) {
                if (!conexion.isClosed()) conexion.close();
                throw error;
            }
            return conexion;
        }

        int cantidadReservas() throws SQLException {
            try (Connection conexion = abrir();
                 Statement sql = conexion.createStatement();
                 ResultSet resultado = sql.executeQuery("SELECT COUNT(*) FROM reservas")) {
                assertTrue(resultado.next());
                return resultado.getInt(1);
            }
        }

        @Override
        public void close() throws SQLException {
            // Nunca eliminar un esquema ajeno ni uno no creado por esta prueba.
            if (!nombre.matches("sf12c4c3_[0-9a-f]{16}")) {
                throw new SQLException("Nombre de esquema temporal inválido: se abortó limpieza");
            }
            try (Connection admin = conectar(""); Statement sql = admin.createStatement()) {
                sql.execute("DROP DATABASE `" + nombre + "`");
                System.out.println("12C4C3: esquema temporal eliminado: " + nombre);
            }
        }
    }

    private static void comenzar(Connection conexion) throws SQLException {
        conexion.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
        conexion.setAutoCommit(false);
        try (Statement sql = conexion.createStatement()) {
            sql.execute("SET SESSION innodb_lock_wait_timeout = 5");
        }
    }

    private static void bloquearPropietarioYCancha(Connection conexion) throws SQLException {
        try (PreparedStatement sql = conexion.prepareStatement(
                "SELECT id FROM users WHERE id=20 FOR UPDATE");
             ResultSet resultado = sql.executeQuery()) {
            if (!resultado.next()) throw new SQLException("Falta propietario de prueba");
        }
        try (PreparedStatement sql = conexion.prepareStatement(
                "SELECT id FROM canchas WHERE id=10 FOR UPDATE");
             ResultSet resultado = sql.executeQuery()) {
            if (!resultado.next()) throw new SQLException("Falta cancha de prueba");
        }
    }

    private static void insertar(Connection conexion, Horario horario) throws SQLException {
        try (PreparedStatement sql = conexion.prepareStatement(
                "INSERT INTO reservas(cancha_id,fecha,hora_inicio,hora_fin,estado) " +
                "VALUES (10,?,?,?,'PENDIENTE')")) {
            sql.setDate(1, java.sql.Date.valueOf(FECHA));
            sql.setTime(2, Time.valueOf(horario.inicio()));
            sql.setTime(3, Time.valueOf(horario.fin()));
            assertEquals(1, sql.executeUpdate());
        }
    }

    private static boolean superpuesta(Connection conexion, Horario horario) throws SQLException {
        try (PreparedStatement sql = conexion.prepareStatement(
                "SELECT COUNT(*) FROM reservas WHERE cancha_id=10 AND fecha=? " +
                "AND estado IN ('PENDIENTE','CONFIRMADA') " +
                "AND hora_inicio < ? AND hora_fin > ?")) {
            sql.setDate(1, java.sql.Date.valueOf(FECHA));
            sql.setTime(2, Time.valueOf(horario.fin()));
            sql.setTime(3, Time.valueOf(horario.inicio()));
            try (ResultSet resultado = sql.executeQuery()) {
                assertTrue(resultado.next());
                return resultado.getLong(1) > 0;
            }
        }
    }

    private Resultado competir(Horario primera, Horario segunda, boolean commitPrimera)
            throws Exception {
        try (EsquemaTemporal prueba = EsquemaTemporal.crear()) {
            CountDownLatch primeraBloqueada = new CountDownLatch(1);
            CountDownLatch segundaIntentando = new CountDownLatch(1);
            CountDownLatch liberarPrimera = new CountDownLatch(1);
            ExecutorService hilos = Executors.newFixedThreadPool(2);
            try {
                Future<Boolean> primeraOperacion = hilos.submit(() -> {
                    try (Connection conexion = prueba.abrir()) {
                        comenzar(conexion);
                        bloquearPropietarioYCancha(conexion);
                        insertar(conexion, primera);
                        primeraBloqueada.countDown();
                        if (!liberarPrimera.await(8, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("Sin señal para liberar primera transacción");
                        }
                        if (commitPrimera) conexion.commit();
                        else conexion.rollback();
                        return commitPrimera;
                    } finally {
                        primeraBloqueada.countDown();
                    }
                });

                assertTrue(primeraBloqueada.await(6, TimeUnit.SECONDS),
                        "No se inició la primera transacción");
                assertFalse(primeraOperacion.isDone(),
                        "La primera transacción no permaneció abierta");

                Future<Boolean> segundaOperacion = hilos.submit(() -> {
                    try (Connection conexion = prueba.abrir()) {
                        comenzar(conexion);
                        segundaIntentando.countDown();
                        bloquearPropietarioYCancha(conexion);
                        if (superpuesta(conexion, segunda)) {
                            conexion.commit();
                            return false;
                        }
                        insertar(conexion, segunda);
                        conexion.commit();
                        return true;
                    }
                });

                assertTrue(segundaIntentando.await(6, TimeUnit.SECONDS),
                        "No se inició la segunda transacción");
                // La primera aún mantiene el bloqueo y una reserva sin commit.
                Thread.sleep(350);
                assertFalse(segundaOperacion.isDone(),
                        "La segunda transacción terminó sin esperar el bloqueo");
                liberarPrimera.countDown();

                boolean primeraGuardada = primeraOperacion.get(10, TimeUnit.SECONDS);
                boolean segundaGuardada = segundaOperacion.get(10, TimeUnit.SECONDS);
                return new Resultado(primeraGuardada, segundaGuardada, prueba.cantidadReservas());
            } finally {
                liberarPrimera.countDown();
                hilos.shutdownNow();
                if (!hilos.awaitTermination(12, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("No terminaron los hilos del test aislado");
                }
            }
        }
    }

    @Test
    void soloUnaReservaCuandoDosTurnosSeSuperponen() throws Exception {
        Resultado r = competir(
                new Horario(LocalTime.of(15, 0), LocalTime.of(16, 0)),
                new Horario(LocalTime.of(15, 30), LocalTime.of(16, 30)), true);
        assertTrue(r.primeraConfirmada());
        assertFalse(r.segundaConfirmada());
        assertEquals(1, r.filas());
    }

    @Test
    void permiteTurnosContiguosBajoConcurrencia() throws Exception {
        Resultado r = competir(
                new Horario(LocalTime.of(14, 0), LocalTime.of(15, 0)),
                new Horario(LocalTime.of(15, 0), LocalTime.of(16, 0)), true);
        assertTrue(r.primeraConfirmada());
        assertTrue(r.segundaConfirmada());
        assertEquals(2, r.filas());
    }

    @Test
    void rollbackDePrimeraTransaccionLiberaTurno() throws Exception {
        Resultado r = competir(
                new Horario(LocalTime.of(15, 0), LocalTime.of(16, 0)),
                new Horario(LocalTime.of(15, 0), LocalTime.of(16, 0)), false);
        assertFalse(r.primeraConfirmada());
        assertTrue(r.segundaConfirmada());
        assertEquals(1, r.filas());
    }
}
