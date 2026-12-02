package com.canchasya.api.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.sql.*;
import static org.junit.jupiter.api.Assertions.*;

/** Limpieza de fixture DEMO 08C6; opt-in y restringida a la base local. */
@EnabledIfSystemProperty(named = "sf08c6.limpiar", matches = "true")
class PagoDemoLimpiar08C6Test {
    @Test
    void borrarSoloLaReservaDemoIndicada() throws Exception {
        long reservaId = Long.parseLong(System.getProperty("sf08c6.demoId", "0"));
        assertTrue(reservaId > 0, "Especificar -Dsf08c6.demoId=ID de la demo creada");
        String url = System.getenv().getOrDefault("SF08C6_JDBC_URL", "jdbc:mysql://127.0.0.1:3306/canchasya?sslMode=DISABLED");
        assertTrue(url.matches("(?i)^jdbc:mysql://(localhost|127\\.0\\.0\\.1)(:\\d+)?/canchasya(\\?.*)?$"));
        assertFalse(url.toLowerCase().contains("aiven"));
        try (Connection con = DriverManager.getConnection(url,
                System.getenv().getOrDefault("SF08C6_DB_USER", "root"),
                System.getenv().getOrDefault("SF08C6_DB_PASSWORD", ""))) {
            con.setAutoCommit(false);
            boolean completado = false;
            try {
                try (Statement s = con.createStatement(); ResultSet rs = s.executeQuery("SELECT DATABASE()")) {
                    assertTrue(rs.next()); assertEquals("canchasya", rs.getString(1));
                }
                long pagoId;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT p.id FROM pagos p INNER JOIN reservas r ON r.id=p.reserva_id " +
                        "WHERE r.id=? AND r.pago_requerido=1 AND r.estado='CONFIRMADA' " +
                        "AND p.estado='APROBADO' AND p.mp_preference_id=? AND p.mp_payment_id=? FOR UPDATE")) {
                    ps.setLong(1, reservaId);
                    ps.setString(2, "sf08c6-demo-" + reservaId);
                    ps.setString(3, "880000000000" + reservaId);
                    try (ResultSet rs = ps.executeQuery()) {
                        assertTrue(rs.next(), "Reserva no es demo 08C6 intacta. No se borra nada.");
                        pagoId = rs.getLong(1);
                        assertFalse(rs.next(), "Hay mas de un pago; no se borra nada");
                    }
                }
                try (PreparedStatement ps = con.prepareStatement("DELETE FROM pagos WHERE id=? AND reserva_id=? AND mp_preference_id=?")) {
                    ps.setLong(1, pagoId); ps.setLong(2, reservaId);
                    ps.setString(3, "sf08c6-demo-" + reservaId);
                    assertEquals(1, ps.executeUpdate());
                }
                try (PreparedStatement ps = con.prepareStatement("DELETE FROM reservas WHERE id=? AND estado='CONFIRMADA' AND pago_requerido=1")) {
                    ps.setLong(1, reservaId); assertEquals(1, ps.executeUpdate());
                }
                con.commit(); completado = true;
                System.out.println("[08C6 LIMPIEZA OK] Reserva demo " + reservaId + " y su pago de prueba eliminados en XAMPP local.");
            } finally {
                if (!completado) con.rollback();
            }
        }
    }
}
