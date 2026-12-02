package com.canchasya.api.service;

import com.canchasya.api.exception.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 08D11C: prueba aislada del validador real de firmas del PagoService.
 * Nunca inicia Spring, consulta la base ni se comunica con Mercado Pago.
 * Utiliza una clave ficticia distinta de MP_WEBHOOK_SECRET.
 */
class PagoWebhook08D11CTest {
    private static final String SECRET = "sf-08d11c-fixture-ninguna-clave-real";
    private static final String PAYMENT_ID = "123456789";
    private static final String REQUEST_ID = "sf-08d11c-unit-request";

    private PagoService servicioAislado() throws Exception {
        Constructor<?>[] constructores = PagoService.class.getDeclaredConstructors();
        assertTrue(constructores.length > 0, "No se encontro constructor en PagoService");
        Constructor<?> constructor = constructores[0];
        constructor.setAccessible(true);
        PagoService servicio = (PagoService) constructor.newInstance(
                new Object[constructor.getParameterCount()]);
        Field campo = PagoService.class.getDeclaredField("webhookSecret");
        campo.setAccessible(true);
        campo.set(servicio, SECRET);
        return servicio;
    }

    private String firma(String id, String req, String ts, String clave) throws Exception {
        String manifiesto = "id:" + id + ";request-id:" + req + ";ts:" + ts + ";";
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(clave.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String hmac = HexFormat.of().formatHex(mac.doFinal(manifiesto.getBytes(StandardCharsets.UTF_8)));
        return "ts=" + ts + ",v1=" + hmac;
    }

    @Test
    void firmaValidaConClaveFicticiaSeAcepta() throws Exception {
        String ts = String.valueOf(System.currentTimeMillis());
        String encabezado = firma(PAYMENT_ID, REQUEST_ID, ts, SECRET);
        assertDoesNotThrow(() -> servicioAislado().validarFirmaWebhook(
                encabezado, REQUEST_ID, PAYMENT_ID));
    }

    @Test
    void firmaGeneradaConOtraClaveSeRechazaCon401() throws Exception {
        String ts = String.valueOf(System.currentTimeMillis());
        String encabezado = firma(PAYMENT_ID, REQUEST_ID, ts, "clave-diferente-e-invalida");
        ApiException error = assertThrows(ApiException.class,
                () -> servicioAislado().validarFirmaWebhook(encabezado, REQUEST_ID, PAYMENT_ID));
        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
    }

    @Test
    void identificadorManipuladoSeRechazaCon401() throws Exception {
        String ts = String.valueOf(System.currentTimeMillis());
        String encabezado = firma(PAYMENT_ID, REQUEST_ID, ts, SECRET);
        ApiException error = assertThrows(ApiException.class,
                () -> servicioAislado().validarFirmaWebhook(encabezado, REQUEST_ID, "987654321"));
        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
    }

    @Test
    void ausenciaDeFirmaSeRechazaCon401() throws Exception {
        ApiException error = assertThrows(ApiException.class,
                () -> servicioAislado().validarFirmaWebhook(null, REQUEST_ID, PAYMENT_ID));
        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
    }

    @Test
    void ausenciaDeDataIdSeRechazaCon401() throws Exception {
        String ts = String.valueOf(System.currentTimeMillis());
        String encabezado = firma(PAYMENT_ID, REQUEST_ID, ts, SECRET);
        ApiException error = assertThrows(ApiException.class,
                () -> servicioAislado().validarFirmaWebhook(encabezado, REQUEST_ID, null));
        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatus());
    }
}