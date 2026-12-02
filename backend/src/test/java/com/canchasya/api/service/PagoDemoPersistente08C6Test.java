package com.canchasya.api.service;

import com.canchasya.api.controller.PagoController;
import com.canchasya.api.model.*;
import com.canchasya.api.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * SOLO prueba manual opt-in LOCAL. Crea una reserva/pago DEMO en MySQL de XAMPP.
 * Procesa un webhook de prueba mediante PagoController + PagoService reales.
 * Las operaciones de repositorio se adaptan a JDBC (NO prueba JPA real).
 * NO es un cobro real. NO debe ejecutarse en producción ni automatizarse en CI.
 */
@EnabledIfSystemProperty(named = "sf08c6.crear", matches = "true")
class PagoDemoPersistente08C6Test {
    private static final String SECRET = "SF08C6_SOLO_LOCAL_CLAVE_FICTICIA";
    private static final BigDecimal MONTO = new BigDecimal("15000.00");

    @Test
    void crearYConfirmarReservaDemoLocal() throws Exception {
        long baseId = Long.parseLong(System.getProperty("sf08c6.reservaBase", "0"));
        assertTrue(baseId > 0, "Indicar -Dsf08c6.reservaBase=ID de una reserva local del jugador");
        String url = System.getenv().getOrDefault("SF08C6_JDBC_URL", "jdbc:mysql://127.0.0.1:3306/canchasya?sslMode=DISABLED");
        assertTrue(url.matches("(?i)^jdbc:mysql://(localhost|127\\.0\\.0\\.1)(:\\d+)?/canchasya(\\?.*)?$"),
                "SEGURIDAD: MySQL exclusivamente en localhost o 127.0.0.1 y base canchasya");
        assertFalse(url.toLowerCase().contains("aiven"));
        String usuario = System.getenv().getOrDefault("SF08C6_DB_USER", "root");
        String clave = System.getenv().getOrDefault("SF08C6_DB_PASSWORD", "");

        try (Connection con = DriverManager.getConnection(url, usuario, clave)) {
            con.setAutoCommit(false);
            boolean confirmar = false;
            try {
                try (Statement s = con.createStatement(); ResultSet rs = s.executeQuery("SELECT DATABASE()")) {
                    assertTrue(rs.next());
                    assertEquals("canchasya", rs.getString(1));
                }

                long jugadorId, canchaId, duenoId;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT r.user_id, r.cancha_id, c.user_id FROM reservas r " +
                                "JOIN canchas c ON c.id=r.cancha_id WHERE r.id=?")) {
                    ps.setLong(1, baseId);
                    try (ResultSet rs = ps.executeQuery()) {
                        assertTrue(rs.next(), "No se encontró la reserva base local " + baseId);
                        jugadorId = rs.getLong(1);
                        canchaId = rs.getLong(2);
                        duenoId = rs.getLong(3);
                    }
                }

                long reservaId;
                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO reservas (user_id, cancha_id, fecha, hora_inicio, hora_fin, monto, estado, pago_requerido, created_at, expires_at) " +
                        "VALUES (?, ?, ?, '02:00:00', '03:00:00', ?, 'PENDIENTE', 1, UTC_TIMESTAMP(6), DATE_ADD(UTC_TIMESTAMP(6), INTERVAL 24 HOUR))",
                        Statement.RETURN_GENERATED_KEYS)) {
                    ps.setLong(1, jugadorId);
                    ps.setLong(2, canchaId);
                    ps.setDate(3, java.sql.Date.valueOf(LocalDate.now().plusDays(7)));
                    ps.setBigDecimal(4, MONTO);
                    assertEquals(1, ps.executeUpdate());
                    try (ResultSet rs = ps.getGeneratedKeys()) {
                        assertTrue(rs.next());
                        reservaId = rs.getLong(1);
                    }
                }

                String preferenciaDemo = "sf08c6-demo-" + reservaId;
                String paymentIdDemo = "880000000000" + reservaId;
                long pagoId;
                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO pagos (reserva_id, monto, estado, mp_preference_id) VALUES (?, ?, 'PENDIENTE', ?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    ps.setLong(1, reservaId);
                    ps.setBigDecimal(2, MONTO);
                    ps.setString(3, preferenciaDemo);
                    assertEquals(1, ps.executeUpdate());
                    try (ResultSet rs = ps.getGeneratedKeys()) {
                        assertTrue(rs.next());
                        pagoId = rs.getLong(1);
                    }
                }
                User jugador = new User(); jugador.setId(jugadorId); jugador.setName("Jugador DEMO 08C6");
                User dueno = new User(); dueno.setId(duenoId); dueno.setName("Dueño DEMO 08C6");
                Cancha cancha = new Cancha(); cancha.setId(canchaId); cancha.setDueno(dueno); cancha.setNombre("Cancha DEMO 08C6");
                Reserva reserva = new Reserva();
                reserva.setId(reservaId); reserva.setCancha(cancha); reserva.setUser(jugador);
                reserva.setMonto(MONTO); reserva.setEstado(EstadoReserva.PENDIENTE);
                reserva.setPagoRequerido(true); reserva.setExpiresAt(Instant.now().plusSeconds(86400));
                Pago pago = new Pago();
                pago.setId(pagoId); pago.setReserva(reserva); pago.setMonto(MONTO);
                pago.setEstado(EstadoPago.PENDIENTE); pago.setMpPreferenceId(preferenciaDemo);

                PagoRepository pagos = mock(PagoRepository.class);
                ReservaRepository reservas = mock(ReservaRepository.class);
                CanchaRepository canchas = mock(CanchaRepository.class);
                MercadoPagoCuentaService cuentas = mock(MercadoPagoCuentaService.class);
                MailService correo = mock(MailService.class);
                NotificacionService notificaciones = mock(NotificacionService.class);
                when(cuentas.accessToken(duenoId)).thenReturn("TOKEN_FICTICIO_08C6");
                when(cuentas.collector(duenoId)).thenReturn("4567");
                when(pagos.findById(pagoId)).thenReturn(Optional.of(pago));
                when(pagos.findByIdForUpdate(pagoId)).thenReturn(Optional.of(pago));
                when(pagos.findByMpPaymentId(anyString())).thenReturn(Optional.empty());
                when(canchas.findByIdForUpdate(canchaId)).thenReturn(Optional.of(cancha));
                when(reservas.findByIdForUpdate(reservaId)).thenReturn(Optional.of(reserva));
                when(reservas.save(any(Reserva.class))).thenAnswer(inv -> {
                    Reserva valor = inv.getArgument(0);
                    try (PreparedStatement ps = con.prepareStatement("UPDATE reservas SET estado=? WHERE id=?")) {
                        ps.setString(1, valor.getEstado().name()); ps.setLong(2, valor.getId());
                        assertEquals(1, ps.executeUpdate());
                    }
                    return valor;
                });
                when(pagos.save(any(Pago.class))).thenAnswer(inv -> {
                    Pago valor = inv.getArgument(0);
                    try (PreparedStatement ps = con.prepareStatement(
                            "UPDATE pagos SET estado=?, mp_payment_id=?, metodo=? WHERE id=?")) {
                        ps.setString(1, valor.getEstado().name());
                        ps.setString(2, valor.getMpPaymentId());
                        ps.setString(3, valor.getMetodo());
                        ps.setLong(4, valor.getId());
                        assertEquals(1, ps.executeUpdate());
                    }
                    return valor;
                });

                String payload = """
                    {"id":%s,"status":"approved","currency_id":"ARS", "transaction_amount":15000.00,
                    "collector_id":4567,"external_reference":"%s","preference_id":"%s","live_mode":false,
                    "payment_method_id":"visa", "date_approved":"2026-10-30T12:00:00Z",
                    "metadata":{"pago_id":"%s","reserva_id":"%s"}}
                    """.formatted(paymentIdDemo, pagoId, preferenciaDemo, pagoId, reservaId);
                WebClient webClient = WebClient.builder().exchangeFunction(req -> {
                    if (!req.url().toString().equals("https://api.mercadopago.com/v1/payments/" + paymentIdDemo)) {
                        return Mono.error(new AssertionError("Solicitud no esperada: " + req.url()));
                    }
                    return Mono.just(ClientResponse.create(HttpStatus.OK)
                            .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                            .body(payload).build());
                }).build();
                PagoService servicio = new PagoService(pagos, reservas, webClient, correo,
                        notificaciones, cuentas, Clock.systemUTC(), canchas);
                ReflectionTestUtils.setField(servicio, "webhookSecret", SECRET);
                ReflectionTestUtils.setField(servicio, "testMode", true);
                PagoController controlador = new PagoController(servicio, cuentas);

                String requestId = "demo-08c6-" + reservaId;
                String ts = Long.toString(System.currentTimeMillis());
                String manifest = "id:" + paymentIdDemo + ";request-id:" + requestId + ";ts:" + ts + ";";
                Mac mac = Mac.getInstance("HmacSHA256");
                mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
                String firma = "ts=" + ts + ",v1=" + HexFormat.of().formatHex(
                        mac.doFinal(manifest.getBytes(StandardCharsets.UTF_8)));
                assertEquals(HttpStatus.OK, controlador.webhook(Map.of("data", Map.of("id", paymentIdDemo)),
                        null, duenoId, "payment", paymentIdDemo, firma, requestId).getStatusCode());
                assertEquals("APROBADO", estado(con, "pagos", pagoId));
                assertEquals("CONFIRMADA", estado(con, "reservas", reservaId));
                verify(correo, times(1)).enviarTicketReserva(reserva);

                // ÚNICO commit opt-in: los registros quedan visibles en Angular LOCAL.
                con.commit();
                confirmar = true;
                System.out.println("[08C6 OK] RESERVA_DEMO_ID=" + reservaId);
                System.out.println("[08C6 OK] PAGO_DEMO_ID=" + pagoId);
                System.out.println("[08C6] DEMO SIMULADA - NO ES UN PAGO REAL. Limpiar después de verla en Angular.");
            } finally {
                if (!confirmar) con.rollback();
            }
        }
    }

    private static String estado(Connection con, String tabla, long id) throws SQLException {
        if (!tabla.equals("reservas") && !tabla.equals("pagos")) throw new IllegalArgumentException();
        try (PreparedStatement ps = con.prepareStatement("SELECT estado FROM " + tabla + " WHERE id=?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                return rs.getString(1);
            }
        }
    }
}
