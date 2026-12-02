package com.canchasya.api.service;

import com.canchasya.api.exception.ApiException;
import com.canchasya.api.repository.CanchaRepository;
import com.canchasya.api.repository.PagoRepository;
import com.canchasya.api.repository.ReservaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.reactive.function.client.WebClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

/** Verifica la firma del SDK real con una clave sintética; nunca usa credenciales reales. */
class PagoFirmaWebhook08BTest {

    private static final String SECRET_LOCAL = "secret-local-de-prueba-08b-no-real";
    private PagoService servicio;

    @BeforeEach
    void preparar() {
        servicio = new PagoService(
                mock(PagoRepository.class),
                mock(ReservaRepository.class),
                WebClient.create(),
                mock(MailService.class),
                mock(NotificacionService.class),
                mock(MercadoPagoCuentaService.class),
                Clock.systemUTC(),
                mock(CanchaRepository.class));
        ReflectionTestUtils.setField(servicio, "webhookSecret", SECRET_LOCAL);
    }

    @Test
    void firmaHmacValidaEsAceptadaPorElSdk() throws Exception {
        String dataId = "123456";
        String requestId = "request-08b-local";
        String ts = String.valueOf(System.currentTimeMillis());
        String manifest = "id:" + dataId + ";request-id:" + requestId + ";ts:" + ts + ";";
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET_LOCAL.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String hash = HexFormat.of().formatHex(mac.doFinal(manifest.getBytes(StandardCharsets.UTF_8)));
        String firma = "ts=" + ts + ",v1=" + hash;
        assertDoesNotThrow(() -> servicio.validarFirmaWebhook(firma, requestId, dataId));
    }

    @Test
    void webhookSinFirmaEsRechazado() {
        ApiException ex = assertThrows(ApiException.class,
                () -> servicio.validarFirmaWebhook(null, "req-08b", "123"));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
    }

    @Test
    void webhookSinRequestIdEsRechazado() {
        ApiException ex = assertThrows(ApiException.class,
                () -> servicio.validarFirmaWebhook("ts=1,v1=1", null, "123"));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
    }

    @Test
    void webhookSinDataIdDeQueryEsRechazado() {
        ApiException ex = assertThrows(ApiException.class,
                () -> servicio.validarFirmaWebhook("ts=1,v1=1", "req-08b", null));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
    }
}
