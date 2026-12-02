package com.canchasya.api.service;

import com.canchasya.api.controller.PagoController;
import com.canchasya.api.exception.ApiException;
import com.canchasya.api.model.Cancha;
import com.canchasya.api.model.EstadoPago;
import com.canchasya.api.model.EstadoReserva;
import com.canchasya.api.model.Pago;
import com.canchasya.api.model.Reserva;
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
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Etapa 08C: flujo controlador -> firma HMAC -> lectura simulada de MP ->
 * validacion -> estados de pago/reserva. No realiza HTTP externo ni usa MySQL.
 * Las credenciales son sinteticas y los repositorios son mocks en memoria.
 */
class PagoConfirmacionAutomatica08CTest {
    private static final String SECRETO = "clave-falsa-exclusiva-pruebas-08c";
    private static final String ID_MP = "1234567";
    private static final long DUENO_ID = 17L;

    private final AtomicReference<String> respuestaRemota = new AtomicReference<>();
    private PagoRepository pagos;
    private ReservaRepository reservas;
    private CanchaRepository canchas;
    private MercadoPagoCuentaService cuentas;
    private MailService correos;
    private NotificacionService avisos;
    private Pago pago;
    private Reserva reserva;
    private PagoController controlador;

    @BeforeEach
    void preparar() {
        pagos = mock(PagoRepository.class);
        reservas = mock(ReservaRepository.class);
        canchas = mock(CanchaRepository.class);
        cuentas = mock(MercadoPagoCuentaService.class);
        correos = mock(MailService.class);
        avisos = mock(NotificacionService.class);

        User dueno = new User();
        dueno.setId(DUENO_ID);
        dueno.setName("Dueno de prueba");
        User jugador = new User();
        jugador.setId(30L);
        jugador.setName("Jugador de prueba");
        Cancha cancha = new Cancha();
        cancha.setId(2L);
        cancha.setDueno(dueno);
        cancha.setNombre("Cancha de prueba");
        reserva = new Reserva();
        reserva.setId(4L);
        reserva.setUser(jugador);
        reserva.setCancha(cancha);
        reserva.setMonto(new BigDecimal("15000.00"));
        reserva.setEstado(EstadoReserva.PENDIENTE);
        reserva.setPagoRequerido(true);
        reserva.setExpiresAt(Instant.now().plusSeconds(3600));
        pago = new Pago();
        pago.setId(5L);
        pago.setReserva(reserva);
        pago.setMonto(new BigDecimal("15000.00"));
        pago.setMpPreferenceId("pref-5");
        pago.setEstado(EstadoPago.PENDIENTE);

        when(cuentas.accessToken(DUENO_ID)).thenReturn("token-simulado-nunca-real");
        when(cuentas.collector(DUENO_ID)).thenReturn("4567");
        when(pagos.findById(5L)).thenReturn(Optional.of(pago));
        when(canchas.findByIdForUpdate(2L)).thenReturn(Optional.of(cancha));
        when(reservas.findByIdForUpdate(4L)).thenReturn(Optional.of(reserva));
        when(pagos.findByIdForUpdate(5L)).thenReturn(Optional.of(pago));
        when(pagos.findByMpPaymentId(ID_MP)).thenReturn(Optional.empty());

        WebClient webClientFalso = WebClient.builder()
                .exchangeFunction(request -> {
                    if (!request.url().toString().equals("https://api.mercadopago.com/v1/payments/" + ID_MP)) {
                        return Mono.error(new AssertionError("Peticion HTTP inesperada: " + request.url()));
                    }
                    return Mono.just(ClientResponse.create(HttpStatus.OK)
                            .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                            .body(respuestaRemota.get())
                            .build());
                }).build();
        PagoService servicio = new PagoService(pagos, reservas, webClientFalso,
                correos, avisos, cuentas, Clock.systemUTC(), canchas);
        ReflectionTestUtils.setField(servicio, "webhookSecret", SECRETO);
        ReflectionTestUtils.setField(servicio, "testMode", true);
        controlador = new PagoController(servicio, cuentas);
        respuestaRemota.set(pagoMp("approved", "ARS", "15000.00", "4567", "pref-5"));
    }

    private String pagoMp(String estado, String moneda, String monto, String collector, String preferencia) {
        return """
                {"id":1234567,"status":"%s","currency_id":"%s",
                "transaction_amount":%s,"collector_id":%s,
                "external_reference":"5","preference_id":"%s",
                "live_mode":false,"payment_method_id":"visa",
                "date_approved":"2026-10-30T12:00:00Z",
                "metadata":{"pago_id":"5","reserva_id":"4"}}
                """.formatted(estado, moneda, monto, collector, preferencia);
    }

    private String firma(String requestId) throws Exception {
        String ts = Long.toString(System.currentTimeMillis());
        String manifest = "id:" + ID_MP + ";request-id:" + requestId + ";ts:" + ts + ";";
        Mac hmac = Mac.getInstance("HmacSHA256");
        hmac.init(new SecretKeySpec(SECRETO.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "ts=" + ts + ",v1=" + HexFormat.of().formatHex(
                hmac.doFinal(manifest.getBytes(StandardCharsets.UTF_8)));
    }

    private void webhook() throws Exception {
        String requestId = "req-local-08c";
        var response = controlador.webhook(Map.of("data", Map.of("id", ID_MP)),
                null, DUENO_ID, "payment", ID_MP, firma(requestId), requestId);
        assertEquals(HttpStatus.OK, response.getStatusCode());
    }

    @Test
    void aprobacionValidaConfirmaReservaYPago() throws Exception {
        webhook();
        assertEquals(EstadoPago.APROBADO, pago.getEstado());
        assertEquals(EstadoReserva.CONFIRMADA, reserva.getEstado());
        assertEquals(ID_MP, pago.getMpPaymentId());
        verify(reservas).save(reserva);
        verify(pagos).save(pago);
        verify(correos).enviarTicketReserva(reserva);
    }

    @Test
    void webhookAprobadoDuplicadoNoEnviaDosTickets() throws Exception {
        webhook();
        webhook();
        assertEquals(EstadoReserva.CONFIRMADA, reserva.getEstado());
        verify(correos, times(1)).enviarTicketReserva(reserva);
        verify(pagos, times(1)).save(pago);
    }

    @Test
    void pagoDeReservaCanceladaNoLaReactiva() throws Exception {
        reserva.setEstado(EstadoReserva.CANCELADA);
        webhook();
        assertEquals(EstadoPago.APROBADO, pago.getEstado());
        assertEquals(EstadoReserva.CANCELADA, reserva.getEstado());
        verify(correos, never()).enviarTicketReserva(any());
    }

    @Test
    void pagoDeReservaVencidaNoLaConfirma() throws Exception {
        reserva.setExpiresAt(Instant.now().minusSeconds(3600));
        webhook();
        assertEquals(EstadoPago.APROBADO, pago.getEstado());
        assertEquals(EstadoReserva.CANCELADA, reserva.getEstado());
        verify(correos, never()).enviarTicketReserva(any());
    }

    @Test
    void reembolsoPosteriorCancelaReservaConfirmada() throws Exception {
        webhook();
        respuestaRemota.set(pagoMp("refunded", "ARS", "15000.00", "4567", "pref-5"));
        webhook();
        assertEquals(EstadoPago.REEMBOLSADO, pago.getEstado());
        assertEquals(EstadoReserva.CANCELADA, reserva.getEstado());
        verify(correos, times(1)).enviarTicketReserva(reserva);
    }

    @Test
    void rechazadoNoConfirmaReserva() throws Exception {
        respuestaRemota.set(pagoMp("rejected", "ARS", "15000.00", "4567", "pref-5"));
        webhook();
        assertEquals(EstadoPago.RECHAZADO, pago.getEstado());
        assertEquals(EstadoReserva.PENDIENTE, reserva.getEstado());
        verify(correos, never()).enviarTicketReserva(any());
    }

    @Test
    void montoIncorrectoEsIgnorado() throws Exception {
        respuestaRemota.set(pagoMp("approved", "ARS", "15001.00", "4567", "pref-5"));
        webhook();
        assertEquals(EstadoPago.PENDIENTE, pago.getEstado());
        assertEquals(EstadoReserva.PENDIENTE, reserva.getEstado());
        verify(pagos, never()).save(any());
    }

    @Test
    void preferenciaIncorrectaEsIgnorada() throws Exception {
        respuestaRemota.set(pagoMp("approved", "ARS", "15000.00", "4567", "pref-otra"));
        webhook();
        assertEquals(EstadoReserva.PENDIENTE, reserva.getEstado());
        verify(pagos, never()).save(any());
    }

    @Test
    void vendedorIncorrectoEsIgnorado() throws Exception {
        respuestaRemota.set(pagoMp("approved", "ARS", "15000.00", "9999", "pref-5"));
        webhook();
        assertEquals(EstadoReserva.PENDIENTE, reserva.getEstado());
        verify(pagos, never()).save(any());
    }

    @Test
    void firmaIncorrectaNoProcesaPago() {
        assertThrows(ApiException.class, () -> controlador.webhook(
                Map.of("data", Map.of("id", ID_MP)), null, DUENO_ID,
                "payment", ID_MP, "ts=1,v1=incorrecta", "req-local-08c"));
        verifyNoInteractions(pagos, reservas, canchas, correos, avisos);
    }
}
