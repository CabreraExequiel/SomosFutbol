package com.canchasya.api.service;

import com.canchasya.api.controller.PagoController;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.Cancha;
import com.canchasya.api.model.EstadoPago;
import com.canchasya.api.model.EstadoReserva;
import com.canchasya.api.model.Pago;
import com.canchasya.api.model.Reserva;
import com.canchasya.api.model.TipoNotificacion;
import com.canchasya.api.model.User;
import com.canchasya.api.repository.CanchaRepository;
import com.canchasya.api.repository.PagoRepository;
import com.canchasya.api.repository.ReservaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Etapa 08D2: regresiones de reembolso con controlador, HMAC y respuesta remota
 * simulada. Sin credenciales ni solicitudes externas, sin MySQL y sin cobros.
 *
 * No valida la semantica de contracargos (charged_back), cuyo tratamiento
 * se auditara separadamente de los reembolsos voluntarios.
 */
class PagoReembolsos08D2Test {
    private static final String SECRETO = "clave-falsa-exclusiva-pruebas-08d2";
    private static final String PAYMENT_ID = "87236611";
    private static final long DUENO_ID = 17L;
    private static final long RESERVA_ID = 4L;
    private static final long PAGO_ID = 5L;

    private final AtomicReference<String> respuesta = new AtomicReference<>();
    private PagoRepository pagos;
    private ReservaRepository reservas;
    private CanchaRepository canchas;
    private NotificacionService avisos;
    private MailService correos;
    private Pago pago;
    private Reserva reserva;
    private User jugador;
    private PagoController controlador;

    @BeforeEach
    void preparar() {
        pagos = mock(PagoRepository.class);
        reservas = mock(ReservaRepository.class);
        canchas = mock(CanchaRepository.class);
        avisos = mock(NotificacionService.class);
        correos = mock(MailService.class);
        MercadoPagoCuentaService cuentas = mock(MercadoPagoCuentaService.class);

        User dueno = new User();
        dueno.setId(DUENO_ID);
        dueno.setName("Dueno de laboratorio");
        jugador = new User();
        jugador.setId(30L);
        jugador.setName("Jugador de laboratorio");

        Cancha cancha = new Cancha();
        cancha.setId(2L);
        cancha.setDueno(dueno);
        cancha.setNombre("Cancha ficticia 08D2");

        reserva = new Reserva();
        reserva.setId(RESERVA_ID);
        reserva.setUser(jugador);
        reserva.setCancha(cancha);
        reserva.setMonto(new BigDecimal("15000.00"));
        reserva.setEstado(EstadoReserva.PENDIENTE);
        reserva.setPagoRequerido(true);
        reserva.setExpiresAt(Instant.parse("2026-12-01T12:00:00Z"));

        pago = new Pago();
        pago.setId(PAGO_ID);
        pago.setReserva(reserva);
        pago.setMonto(new BigDecimal("15000.00"));
        pago.setMpPreferenceId("pref-08d2");
        pago.setEstado(EstadoPago.PENDIENTE);

        when(cuentas.accessToken(DUENO_ID)).thenReturn("token-exclusivamente-simulado");
        when(cuentas.collector(DUENO_ID)).thenReturn("4567");
        when(pagos.findById(PAGO_ID)).thenReturn(Optional.of(pago));
        when(canchas.findByIdForUpdate(2L)).thenReturn(Optional.of(cancha));
        when(reservas.findByIdForUpdate(RESERVA_ID)).thenReturn(Optional.of(reserva));
        when(pagos.findByIdForUpdate(PAGO_ID)).thenReturn(Optional.of(pago));
        when(pagos.findByMpPaymentId(PAYMENT_ID)).thenReturn(Optional.empty());

        WebClient webClientSimulado = WebClient.builder()
                .exchangeFunction(request -> {
                    String esperado = "https://api.mercadopago.com/v1/payments/" + PAYMENT_ID;
                    if (!esperado.equals(request.url().toString())) {
                        return Mono.error(new AssertionError(
                                "La prueba intento acceder a una URL no simulada: " + request.url()));
                    }
                    return Mono.just(ClientResponse.create(HttpStatus.OK)
                            .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                            .body(respuesta.get())
                            .build());
                }).build();

        PagoService servicio = new PagoService(pagos, reservas, webClientSimulado,
                correos, avisos, cuentas,
                Clock.fixed(Instant.parse("2026-10-30T15:00:00Z"), ZoneOffset.UTC), canchas);
        ReflectionTestUtils.setField(servicio, "webhookSecret", SECRETO);
        ReflectionTestUtils.setField(servicio, "testMode", true);
        controlador = new PagoController(servicio, cuentas);
        respuesta.set(remoto("approved", "15000.00", "pref-08d2", "4567", PAYMENT_ID));
    }

    private String remoto(String status, String monto, String preferencia, String cobrador, String id) {
        return """
                {"id":%s,"status":"%s","currency_id":"ARS",
                "transaction_amount":%s,"collector_id":%s,
                "external_reference":"5","preference_id":"%s",
                "live_mode":false,"payment_method_id":"visa",
                "date_approved":"2026-10-30T14:00:00Z",
                "metadata":{"pago_id":"5","reserva_id":"4"}}
                """.formatted(id, status, monto, cobrador, preferencia);
    }

    private String firmaValida(String reqId) throws Exception {
        String ts = Long.toString(System.currentTimeMillis());
        String manifest = "id:" + PAYMENT_ID + ";request-id:" + reqId + ";ts:" + ts + ";";
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRETO.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "ts=" + ts + ",v1=" + HexFormat.of().formatHex(
                mac.doFinal(manifest.getBytes(StandardCharsets.UTF_8)));
    }

    private void enviar() throws Exception {
        String requestId = "req-08d2-local";
        var response = controlador.webhook(Map.of("data", Map.of("id", PAYMENT_ID)),
                null, DUENO_ID, "payment", PAYMENT_ID, firmaValida(requestId), requestId);
        assertEquals(HttpStatus.OK, response.getStatusCode());
    }

    private void respuesta(String estado) {
        respuesta.set(remoto(estado, "15000.00", "pref-08d2", "4567", PAYMENT_ID));
    }

    private void aprobar() throws Exception {
        respuesta("approved");
        enviar();
        assertEquals(EstadoPago.APROBADO, pago.getEstado());
        assertEquals(EstadoReserva.CONFIRMADA, reserva.getEstado());
    }

    private void verificarAvisoReembolso(int veces) {
        verify(avisos, times(veces)).crear(
                eq(jugador), isNull(), eq(TipoNotificacion.PAGO),
                eq("Pago reembolsado"), anyString(), eq("/reservas"), eq(RESERVA_ID));
    }

    @Test
    void reembolsoPosteriorAAprobacionCancelaReservaYNotificaUnaVez() throws Exception {
        aprobar();
        respuesta("refunded");
        enviar();
        assertEquals(EstadoPago.REEMBOLSADO, pago.getEstado());
        assertEquals(EstadoReserva.CANCELADA, reserva.getEstado());
        verify(pagos, times(2)).save(pago);
        verify(reservas, times(2)).save(reserva);
        verify(correos, times(1)).enviarTicketReserva(reserva);
        verificarAvisoReembolso(1);
    }

    @Test
    void webhookReembolsadoRepetidoNoRepiteAvisoNiEscritura() throws Exception {
        aprobar();
        respuesta("refunded");
        enviar();
        enviar();
        assertEquals(EstadoPago.REEMBOLSADO, pago.getEstado());
        assertEquals(EstadoReserva.CANCELADA, reserva.getEstado());
        verificarAvisoReembolso(1);
        verify(pagos, times(2)).save(pago);
    }

    @Test
    void aprobacionTardiaNoReviveUnaReservaYaReembolsada() throws Exception {
        aprobar();
        respuesta("refunded");
        enviar();
        respuesta("approved");
        enviar();
        assertEquals(EstadoPago.REEMBOLSADO, pago.getEstado());
        assertEquals(EstadoReserva.CANCELADA, reserva.getEstado());
        verify(correos, times(1)).enviarTicketReserva(reserva);
        verificarAvisoReembolso(1);
        verify(pagos, times(2)).save(pago);
    }

    @Test
    void rechazoTardioNoReemplazaEstadoReembolsado() throws Exception {
        aprobar();
        respuesta("refunded");
        enviar();
        respuesta("rejected");
        enviar();
        assertEquals(EstadoPago.REEMBOLSADO, pago.getEstado());
        assertEquals(EstadoReserva.CANCELADA, reserva.getEstado());
        verificarAvisoReembolso(1);
        verify(pagos, times(2)).save(pago);
    }

    @Test
    void reembolsoAunqueNoHayaLlegadoWebhookAprobadoCancelaLaReserva() throws Exception {
        respuesta("refunded");
        enviar();
        assertEquals(EstadoPago.REEMBOLSADO, pago.getEstado());
        assertEquals(EstadoReserva.CANCELADA, reserva.getEstado());
        verify(correos, never()).enviarTicketReserva(any());
        verificarAvisoReembolso(1);
        verify(pagos).save(pago);
    }

    @Test
    void reembolsoDeReservaYaCanceladaNoDuplicaCancelacion() throws Exception {
        pago.setEstado(EstadoPago.APROBADO);
        pago.setMpPaymentId(PAYMENT_ID);
        reserva.setEstado(EstadoReserva.CANCELADA);
        respuesta("refunded");
        enviar();
        assertEquals(EstadoPago.REEMBOLSADO, pago.getEstado());
        verify(reservas, never()).save(any());
        verify(pagos).save(pago);
        verificarAvisoReembolso(1);
    }

    @Test
    void firmaInvalidaDeUnRefundNoCambiaEstados() {
        pago.setEstado(EstadoPago.APROBADO);
        reserva.setEstado(EstadoReserva.CONFIRMADA);
        respuesta("refunded");
        assertThrows(ApiException.class, () -> controlador.webhook(
                Map.of("data", Map.of("id", PAYMENT_ID)), null, DUENO_ID,
                "payment", PAYMENT_ID, "ts=1,v1=no-valida", "req-08d2-local"));
        assertEquals(EstadoPago.APROBADO, pago.getEstado());
        assertEquals(EstadoReserva.CONFIRMADA, reserva.getEstado());
        verifyNoInteractions(pagos, reservas, canchas, avisos, correos);
    }

    @Test
    void montoIncorrectoEnRefundNoCambiaEstadoDePagoAprobado() throws Exception {
        aprobar();
        respuesta.set(remoto("refunded", "25000.00", "pref-08d2", "4567", PAYMENT_ID));
        enviar();
        assertEquals(EstadoPago.APROBADO, pago.getEstado());
        assertEquals(EstadoReserva.CONFIRMADA, reserva.getEstado());
        verificarAvisoReembolso(0);
        verify(pagos, times(1)).save(pago);
    }

    @Test
    void preferenciaIncorrectaEnRefundEsIgnorada() throws Exception {
        aprobar();
        respuesta.set(remoto("refunded", "15000.00", "pref-de-otro-pago", "4567", PAYMENT_ID));
        enviar();
        assertEquals(EstadoPago.APROBADO, pago.getEstado());
        assertEquals(EstadoReserva.CONFIRMADA, reserva.getEstado());
        verificarAvisoReembolso(0);
        verify(pagos, times(1)).save(pago);
    }

    @Test
    void cobradorDistintoEnRefundEsIgnorado() throws Exception {
        aprobar();
        respuesta.set(remoto("refunded", "15000.00", "pref-08d2", "9999", PAYMENT_ID));
        enviar();
        assertEquals(EstadoPago.APROBADO, pago.getEstado());
        assertEquals(EstadoReserva.CONFIRMADA, reserva.getEstado());
        verificarAvisoReembolso(0);
        verify(pagos, times(1)).save(pago);
    }

    @Test
    void idRemotoDistintoEnRefundEsIgnorado() throws Exception {
        aprobar();
        respuesta.set(remoto("refunded", "15000.00", "pref-08d2", "4567", "999999"));
        enviar();
        assertEquals(EstadoPago.APROBADO, pago.getEstado());
        assertEquals(EstadoReserva.CONFIRMADA, reserva.getEstado());
        verificarAvisoReembolso(0);
        verify(pagos, times(1)).save(pago);
    }
}
