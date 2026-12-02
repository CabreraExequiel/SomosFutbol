package com.canchasya.api.service;

import com.canchasya.api.controller.PagoController;
import com.canchasya.api.model.Cancha;
import com.canchasya.api.model.EstadoPago;
import com.canchasya.api.model.EstadoReserva;
import com.canchasya.api.model.Pago;
import com.canchasya.api.model.Reserva;
import com.canchasya.api.model.User;
import com.canchasya.api.repository.CanchaRepository;
import com.canchasya.api.repository.PagoRepository;
import com.canchasya.api.repository.ReservaRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * 08C4: opt-in de XAMPP/MySQL LOCAL exclusivamente.
 * Usa PagoService/PagoController reales, WebClient simulado, y adaptadores
 * Mockito/JDBC para escribir en una transaccion de MySQL que SIEMPRE revierte.
 * NO prueba el mapeo JPA real ni deja reservas visibles en Angular.
 * NO invoca endpoints de Mercado Pago ni utiliza credenciales MP.
 */
@EnabledIfSystemProperty(named = "sf08c4.mysql", matches = "true")
class PagoPersistenciaMysql08C4Test {
    private static final String SECRETO = "sf-clave-sintetica-solo-tests-08c4";
    private static final String PAYMENT_ID = "8877665544";
    private static final BigDecimal MONTO = new BigDecimal("15000.00");
    private Connection conn;
    private Pago pago;
    private Reserva reserva;
    private PagoController controlador;
    private MailService correo;
    private final AtomicReference<String> remoto = new AtomicReference<>();
    private long duenoId;
    private String preferenceId;

    @BeforeEach
    void preparar() throws Exception {
        String url = System.getenv().getOrDefault("SF08C4_JDBC_URL", "jdbc:mysql://127.0.0.1:3306/canchasya?sslMode=DISABLED");
        assertTrue(url.matches("(?i)^jdbc:mysql://(localhost|127\\.0\\.0\\.1)(:\\d+)?/canchasya(\\?.*)?$"),
                "SEGURIDAD: 08C4 solo acepta MySQL local 127.0.0.1/localhost y esquema canchasya; nunca Aiven");
        assertFalse(url.toLowerCase().contains("aiven"));
        String user = System.getenv().getOrDefault("SF08C4_DB_USER", "root");
        String password = System.getenv().getOrDefault("SF08C4_DB_PASSWORD", "");
        conn = DriverManager.getConnection(url, user, password);
        conn.setAutoCommit(false);
        try {
            try (Statement s = conn.createStatement(); ResultSet rs = s.executeQuery("SELECT DATABASE()")) {
                assertTrue(rs.next());
                assertEquals("canchasya", rs.getString(1), "La conexion debe usar SOLO canchasya local");
            }
            long canchaId;
            try (Statement s = conn.createStatement(); ResultSet rs = s.executeQuery(
                    "SELECT c.id, c.user_id FROM canchas c JOIN users u ON u.id = c.user_id ORDER BY c.id LIMIT 1")) {
                assertTrue(rs.next(), "XAMPP local necesita al menos una cancha con dueno para esta prueba");
                canchaId = rs.getLong(1);
                duenoId = rs.getLong(2);
            }
            long jugadorId;
            try (Statement s = conn.createStatement(); ResultSet rs = s.executeQuery("SELECT id FROM users ORDER BY id LIMIT 1")) {
                assertTrue(rs.next(), "XAMPP local necesita al menos un usuario");
                jugadorId = rs.getLong(1);
            }
            long reservaId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO reservas (user_id, cancha_id, fecha, hora_inicio, hora_fin, monto, estado, pago_requerido, created_at, expires_at) " +
                    "VALUES (?, ?, ?, '02:00:00', '03:00:00', ?, 'PENDIENTE', 1, UTC_TIMESTAMP(6), DATE_ADD(UTC_TIMESTAMP(6), INTERVAL 3 HOUR))",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setLong(1, jugadorId);
                ps.setLong(2, canchaId);
                ps.setDate(3, java.sql.Date.valueOf(LocalDate.now().plusDays(60)));
                ps.setBigDecimal(4, MONTO);
                assertEquals(1, ps.executeUpdate());
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    assertTrue(keys.next());
                    reservaId = keys.getLong(1);
                }
            }
            long pagoId;
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO pagos (reserva_id, monto, estado, mp_preference_id) VALUES (?, ?, 'PENDIENTE', ?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                preferenceId = "pref-sf08c4-" + reservaId;
                ps.setLong(1, reservaId);
                ps.setBigDecimal(2, MONTO);
                ps.setString(3, preferenceId);
                assertEquals(1, ps.executeUpdate());
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    assertTrue(keys.next());
                    pagoId = keys.getLong(1);
                }
            }

            User dueno = new User();
            dueno.setId(duenoId);
            dueno.setName("Dueno local 08C4");
            User jugador = new User();
            jugador.setId(jugadorId);
            jugador.setName("Jugador local 08C4");
            Cancha cancha = new Cancha();
            cancha.setId(canchaId);
            cancha.setDueno(dueno);
            cancha.setNombre("Cancha local 08C4");
            reserva = new Reserva();
            reserva.setId(reservaId);
            reserva.setUser(jugador);
            reserva.setCancha(cancha);
            reserva.setMonto(MONTO);
            reserva.setEstado(EstadoReserva.PENDIENTE);
            reserva.setPagoRequerido(true);
            reserva.setExpiresAt(Instant.now().plusSeconds(3600 * 2));
            pago = new Pago();
            pago.setId(pagoId);
            pago.setReserva(reserva);
            pago.setMonto(MONTO);
            pago.setMpPreferenceId(preferenceId);
            pago.setEstado(EstadoPago.PENDIENTE);

            PagoRepository pagos = mock(PagoRepository.class);
            ReservaRepository reservas = mock(ReservaRepository.class);
            CanchaRepository canchas = mock(CanchaRepository.class);
            MercadoPagoCuentaService cuentas = mock(MercadoPagoCuentaService.class);
            correo = mock(MailService.class);
            NotificacionService notificaciones = mock(NotificacionService.class);

            when(cuentas.accessToken(duenoId)).thenReturn("TOKEN_FICTICIO_NUNCA_REAL");
            when(cuentas.collector(duenoId)).thenReturn("4567");
            when(pagos.findById(pagoId)).thenReturn(Optional.of(pago));
            when(pagos.findByIdForUpdate(pagoId)).thenReturn(Optional.of(pago));
            when(pagos.findByMpPaymentId(anyString())).thenReturn(Optional.empty());
            when(canchas.findByIdForUpdate(canchaId)).thenReturn(Optional.of(cancha));
            when(reservas.findByIdForUpdate(reservaId)).thenReturn(Optional.of(reserva));

            // Adaptadores de prueba: graban en la misma transaccion JDBC local.
            // No son el repositorio Spring Data JPA real.
            when(reservas.save(any(Reserva.class))).thenAnswer(inv -> {
                Reserva r = inv.getArgument(0);
                try (PreparedStatement ps = conn.prepareStatement("UPDATE reservas SET estado=? WHERE id=?")) {
                    ps.setString(1, r.getEstado().name());
                    ps.setLong(2, r.getId());
                    assertEquals(1, ps.executeUpdate());
                }
                return r;
            });
            when(pagos.save(any(Pago.class))).thenAnswer(inv -> {
                Pago p = inv.getArgument(0);
                try (PreparedStatement ps = conn.prepareStatement("UPDATE pagos SET estado=?, mp_payment_id=?, metodo=? WHERE id=?")) {
                    ps.setString(1, p.getEstado().name());
                    ps.setString(2, p.getMpPaymentId());
                    ps.setString(3, p.getMetodo());
                    ps.setLong(4, p.getId());
                    assertEquals(1, ps.executeUpdate());
                }
                return p;
            });

            WebClient webClientSimulado = WebClient.builder()
                    .exchangeFunction(request -> {
                        if (!request.url().toString().equals("https://api.mercadopago.com/v1/payments/" + PAYMENT_ID)) {
                            return Mono.error(new AssertionError("Solicitud saliente inesperada: " + request.url()));
                        }
                        return Mono.just(ClientResponse.create(HttpStatus.OK)
                                .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                                .body(remoto.get()).build());
                    }).build();
            PagoService servicio = new PagoService(pagos, reservas, webClientSimulado,
                    correo, notificaciones, cuentas, Clock.systemUTC(), canchas);
            ReflectionTestUtils.setField(servicio, "webhookSecret", SECRETO);
            ReflectionTestUtils.setField(servicio, "testMode", true);
            controlador = new PagoController(servicio, cuentas);
            remoto.set(pagoRemoto("approved", "15000.00"));
        } catch (Exception | Error ex) {
            if (conn != null) { conn.rollback(); conn.close(); conn = null; }
            throw ex;
        }
    }

    @AfterEach
    void revertirTodo() throws SQLException {
        if (conn != null) {
            try { conn.rollback(); } finally { conn.close(); conn = null; }
        }
    }

    private String pagoRemoto(String estado, String monto) {
        return """
                {"id":8877665544,"status":"%s","currency_id":"ARS",
                "transaction_amount":%s,"collector_id":4567,
                "external_reference":"%s","preference_id":"%s",
                "live_mode":false,"payment_method_id":"visa",
                "date_approved":"2026-10-30T12:00:00Z",
                "metadata":{"pago_id":"%s","reserva_id":"%s"}}
                """.formatted(estado, monto, pago.getId(), preferenceId, pago.getId(), reserva.getId());
    }

    private String firma(String requestId) throws Exception {
        String ts = Long.toString(System.currentTimeMillis());
        String manifest = "id:" + PAYMENT_ID + ";request-id:" + requestId + ";ts:" + ts + ";";
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRETO.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "ts=" + ts + ",v1=" + HexFormat.of().formatHex(mac.doFinal(manifest.getBytes(StandardCharsets.UTF_8)));
    }

    private void entregarWebhook() throws Exception {
        String requestId = "req-local-08c4";
        assertEquals(HttpStatus.OK, controlador.webhook(
                Map.of("data", Map.of("id", PAYMENT_ID)), null, duenoId,
                "payment", PAYMENT_ID, firma(requestId), requestId).getStatusCode());
    }

    private String estadoSql(String tabla, long id) throws SQLException {
        if (!tabla.equals("reservas") && !tabla.equals("pagos")) throw new IllegalArgumentException("tabla no permitida");
        try (PreparedStatement ps = conn.prepareStatement("SELECT estado FROM " + tabla + " WHERE id=?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                return rs.getString(1);
            }
        }
    }

    @Test
    void aprobadoActualizaEstadosDentroDeMysqlLocal() throws Exception {
        assertEquals("PENDIENTE", estadoSql("reservas", reserva.getId()));
        entregarWebhook();
        assertEquals("APROBADO", estadoSql("pagos", pago.getId()));
        assertEquals("CONFIRMADA", estadoSql("reservas", reserva.getId()));
        verify(correo, times(1)).enviarTicketReserva(reserva);
    }

    @Test
    void repeticionDelWebhookNoVuelveANotificar() throws Exception {
        entregarWebhook();
        entregarWebhook();
        assertEquals("CONFIRMADA", estadoSql("reservas", reserva.getId()));
        assertEquals("APROBADO", estadoSql("pagos", pago.getId()));
        verify(correo, times(1)).enviarTicketReserva(reserva);
    }

    @Test
    void pagoRechazadoNoConfirmaReserva() throws Exception {
        remoto.set(pagoRemoto("rejected", "15000.00"));
        entregarWebhook();
        assertEquals("RECHAZADO", estadoSql("pagos", pago.getId()));
        assertEquals("PENDIENTE", estadoSql("reservas", reserva.getId()));
        verify(correo, never()).enviarTicketReserva(any());
    }

    @Test
    void importeIncorrectoNoModificaRegistros() throws Exception {
        remoto.set(pagoRemoto("approved", "15001.00"));
        entregarWebhook();
        assertEquals("PENDIENTE", estadoSql("pagos", pago.getId()));
        assertEquals("PENDIENTE", estadoSql("reservas", reserva.getId()));
        verify(correo, never()).enviarTicketReserva(any());
    }

    @Test
    void reembolsoCancelaReservaPreviamenteConfirmada() throws Exception {
        entregarWebhook();
        remoto.set(pagoRemoto("refunded", "15000.00"));
        entregarWebhook();
        assertEquals("REEMBOLSADO", estadoSql("pagos", pago.getId()));
        assertEquals("CANCELADA", estadoSql("reservas", reserva.getId()));
        verify(correo, times(1)).enviarTicketReserva(reserva);
    }
}
