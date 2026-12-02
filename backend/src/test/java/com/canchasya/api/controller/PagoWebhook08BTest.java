package com.canchasya.api.controller;

import com.canchasya.api.exception.ApiException;
import com.canchasya.api.service.MercadoPagoCuentaService;
import com.canchasya.api.service.PagoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

/** Etapa 08B: pruebas aisladas del controlador. No realizan cobros ni usan MySQL. */
class PagoWebhook08BTest {

    private PagoController controller;
    private PagoService pagos;
    private MercadoPagoCuentaService cuentas;

    @BeforeEach
    void preparar() {
        pagos = mock(PagoService.class);
        cuentas = mock(MercadoPagoCuentaService.class);
        controller = new PagoController(pagos, cuentas);
    }

    @Test
    void webhookPaymentUsaIdDeQueryYVendedor() {
        var response = controller.webhook(
                Map.of("data", Map.of("id", "999")),
                null, 17L, "payment", "123", "firma", "req-08b");
        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(pagos).validarFirmaWebhook("firma", "req-08b", "123");
        verify(pagos).procesarWebhook("123", 17L);
        verifyNoInteractions(cuentas);
    }

    @Test
    void webhookPaymentAceptaTopicComoAlternativaAlType() {
        var response = controller.webhook(
                Map.of("data", Map.of("id", "123")),
                "payment", 17L, null, "123", "firma", "req-08b");
        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(pagos).validarFirmaWebhook("firma", "req-08b", "123");
        verify(pagos).procesarWebhook("123", 17L);
    }

    @Test
    void identificaVendedorPorUserIdCuandoNoHaySellerId() {
        when(cuentas.duenoPorCuenta("98765")).thenReturn(17L);
        var response = controller.webhook(
                Map.of("user_id", 98765, "data", Map.of("id", "123")),
                null, null, "payment", "123", "firma", "req-08b");
        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(cuentas).duenoPorCuenta("98765");
        verify(pagos).procesarWebhook("123", 17L);
    }

    @Test
    void ignoraEventosNoPaymentSinModificarNada() {
        var response = controller.webhook(
                Map.of("data", Map.of("id", "123")),
                null, 17L, "merchant_order", "123", null, null);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        verifyNoInteractions(pagos, cuentas);
    }

    @Test
    void firmaRechazadaImpideProcesarPago() {
        doThrow(new ApiException("Firma de webhook invalida", HttpStatus.UNAUTHORIZED))
                .when(pagos).validarFirmaWebhook("incorrecta", "req-08b", "123");
        assertThrows(ApiException.class, () -> controller.webhook(
                Map.of("data", Map.of("id", "123")),
                null, 17L, "payment", "123", "incorrecta", "req-08b"));
        verify(pagos, never()).procesarWebhook(anyString(), any());
    }

    @Test
    void idSoloEnBodyNoReemplazaIdFirmadoDeQuery() {
        doThrow(new ApiException("Falta data.id firmado", HttpStatus.UNAUTHORIZED))
                .when(pagos).validarFirmaWebhook("firma", "req-08b", null);
        assertThrows(ApiException.class, () -> controller.webhook(
                Map.of("data", Map.of("id", "123")),
                null, 17L, "payment", null, "firma", "req-08b"));
        verify(pagos, never()).procesarWebhook(anyString(), any());
    }

    @Test
    void idNoInformadoNoSeProcesa() {
        doThrow(new ApiException("Falta data.id firmado", HttpStatus.UNAUTHORIZED))
                .when(pagos).validarFirmaWebhook(null, "req-08b", null);
        assertThrows(ApiException.class, () -> controller.webhook(
                Map.of(), null, 17L, "payment", null, null, "req-08b"));
        verify(pagos, never()).procesarWebhook(anyString(), any());
    }
}
