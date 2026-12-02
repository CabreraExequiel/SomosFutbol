package com.canchasya.api.controller;

import com.canchasya.api.exception.ApiException;
import com.canchasya.api.service.MercadoPagoCuentaService;
import com.canchasya.api.service.PagoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.lang.reflect.Constructor;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 08D11D: prueba HTTP aislada con MockMvc del controlador REAL y validador REAL.
 * Sin servidor TCP, contexto de Spring Boot, filtros de seguridad, BD ni APIs externas.
 * TestErrorAdvice imita la traduccion a codigo HTTP de ApiException; el advice real
 * de la aplicacion NO forma parte de este test (requiere prueba de integracion aparte).
 */
class PagoWebhookHttp08D11DTest {
    private static final String SECRET = "sf-08d11d-fixture-sin-clave-real";
    private static final String PAYMENT_ID = "123456789";
    private static final String REQUEST_ID = "sf-08d11d-unit-request";
    private MockMvc http;
    private PagoService service;

    @BeforeEach
    void prepararSinConexiones() throws Exception {
        Constructor<?>[] constructors = PagoService.class.getDeclaredConstructors();
        assertTrue(constructors.length > 0, "No se encontro constructor de PagoService");
        Constructor<?> ctor = constructors[0];
        ctor.setAccessible(true);
        Object[] nullDeps = new Object[ctor.getParameterCount()];
        PagoService bare = (PagoService) ctor.newInstance(nullDeps);
        service = spy(bare);
        ReflectionTestUtils.setField(service, "webhookSecret", SECRET);
        // Nunca llamar a DB, Mercado Pago ni cambiar una reserva, incluso con firma valida.
        doNothing().when(service).procesarWebhook(anyString(), any());
        PagoController controller = new PagoController(service, mock(MercadoPagoCuentaService.class));
        http = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new TestErrorAdvice())
                .build();
    }

    private static String firma(String id, String requestId, String ts, String secret) throws Exception {
        String manifest = "id:" + id + ";request-id:" + requestId + ";ts:" + ts + ";";
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String hex = HexFormat.of().formatHex(mac.doFinal(manifest.getBytes(StandardCharsets.UTF_8)));
        return "ts=" + ts + ",v1=" + hex;
    }

    @Test
    void webhookPaymentSinFirmaResponde401() throws Exception {
        http.perform(post("/api/pagos/webhook")
                        .param("type", "payment").param("data.id", PAYMENT_ID))
                .andExpect(status().isUnauthorized());
        verify(service, never()).procesarWebhook(anyString(), any());
    }

    @Test
    void webhookPaymentConFirmaFalsaResponde401() throws Exception {
        String ts = String.valueOf(System.currentTimeMillis());
        http.perform(post("/api/pagos/webhook")
                        .param("type", "payment").param("data.id", PAYMENT_ID)
                        .header("x-signature", firma(PAYMENT_ID, REQUEST_ID, ts, "otra-clave-ficticia"))
                        .header("x-request-id", REQUEST_ID))
                .andExpect(status().isUnauthorized());
        verify(service, never()).procesarWebhook(anyString(), any());
    }

    @Test
    void webhookPaymentConIdManipuladoResponde401() throws Exception {
        String ts = String.valueOf(System.currentTimeMillis());
        http.perform(post("/api/pagos/webhook")
                        .param("type", "payment").param("data.id", "987654321")
                        .header("x-signature", firma(PAYMENT_ID, REQUEST_ID, ts, SECRET))
                        .header("x-request-id", REQUEST_ID))
                .andExpect(status().isUnauthorized());
        verify(service, never()).procesarWebhook(anyString(), any());
    }

    @Test
    void webhookPaymentIdSoloEnJsonSinQueryResponde401() throws Exception {
        String ts = String.valueOf(System.currentTimeMillis());
        http.perform(post("/api/pagos/webhook")
                        .param("type", "payment")
                        .contentType("application/json")
                        .content("{\"data\":{\"id\":\"" + PAYMENT_ID + "\"}}")
                        .header("x-signature", firma(PAYMENT_ID, REQUEST_ID, ts, SECRET))
                        .header("x-request-id", REQUEST_ID))
                .andExpect(status().isUnauthorized());
        verify(service, never()).procesarWebhook(anyString(), any());
    }

    @Test
    void webhookPaymentConFirmaValidaResponde200SinProcesarPagoReal() throws Exception {
        String ts = String.valueOf(System.currentTimeMillis());
        http.perform(post("/api/pagos/webhook")
                        .param("type", "payment").param("data.id", PAYMENT_ID)
                        .header("x-signature", firma(PAYMENT_ID, REQUEST_ID, ts, SECRET))
                        .header("x-request-id", REQUEST_ID))
                .andExpect(status().isOk());
        // Se invoca el metodo pero su implementacion esta anulada por el spy.
        verify(service).procesarWebhook(PAYMENT_ID, null);
    }

    @Test
    void eventoAjenoAPaymentSeIgnoraSinProcesarPago() throws Exception {
        http.perform(post("/api/pagos/webhook").param("type", "merchant_order"))
                .andExpect(status().isOk());
        verify(service, never()).procesarWebhook(anyString(), any());
    }

    @RestControllerAdvice
    static class TestErrorAdvice {
        @ExceptionHandler(ApiException.class)
        ResponseEntity<Void> manejar(ApiException ex) {
            return ResponseEntity.status(ex.getStatus()).build();
        }
    }
}
