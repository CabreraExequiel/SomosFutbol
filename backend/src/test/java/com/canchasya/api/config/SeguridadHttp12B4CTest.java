package com.canchasya.api.config;

import com.canchasya.api.controller.MercadoPagoCuentaController;
import com.canchasya.api.security.JwtAuthFilter;
import com.canchasya.api.service.MercadoPagoCuentaService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.DefaultCorsProcessor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/**
 * Etapa 12B4C: tests unitarios de configuracion CORS y atributos de cookie OAuth.
 * No levantan el backend, no abren conexiones ni envian pagos a Mercado Pago.
 */
class SeguridadHttp12B4CTest {

    private SecurityConfig seguridadConOrigenes(String origenes) {
        SecurityConfig security = new SecurityConfig(
                mock(JwtAuthFilter.class), mock(UserDetailsService.class));
        ReflectionTestUtils.setField(security, "allowedOrigins", origenes);
        return security;
    }

    private MockHttpServletResponse procesarPreflight(
            CorsConfigurationSource source, String origen, String metodo, String headers) {
        MockHttpServletRequest request =
                new MockHttpServletRequest("OPTIONS", "/api/admin/resumen");
        request.setServletPath("/api/admin/resumen");
        request.addHeader(HttpHeaders.ORIGIN, origen);
        request.addHeader(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, metodo);
        if (headers != null) {
            request.addHeader(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, headers);
        }
        CorsConfiguration configuration = source.getCorsConfiguration(request);
        assertNotNull(configuration, "La configuracion CORS debe estar registrada para /**");
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertDoesNotThrow(() -> new DefaultCorsProcessor().processRequest(configuration, request, response));
        return response;
    }

    @Test
    void origenLocalPermitidoEnPreflightConAuthorization() {
        var cors = seguridadConOrigenes("http://localhost:4200").corsConfigurationSource();
        var response = procesarPreflight(cors, "http://localhost:4200", "GET", "authorization");
        assertEquals(200, response.getStatus());
        assertEquals("http://localhost:4200", response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
        assertEquals("true", response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
    }

    @Test
    void origenDesconocidoEsRechazadoSinReflejarlo() {
        var cors = seguridadConOrigenes("http://localhost:4200").corsConfigurationSource();
        var response = procesarPreflight(cors, "https://externo-no-permitido.example", "GET", "authorization");
        assertEquals(403, response.getStatus());
        assertNull(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    void variosOrigenesSeSeparanYRecortanCorrectamente() {
        var cors = seguridadConOrigenes(
                " http://localhost:4200, https://somos-futbol.com.ar ").corsConfigurationSource();
        var response = procesarPreflight(cors, "https://somos-futbol.com.ar", "GET", "authorization");
        assertEquals(200, response.getStatus());
        assertEquals("https://somos-futbol.com.ar", response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    void cabeceraArbitrariaNoEstaAutorizada() {
        var cors = seguridadConOrigenes("http://localhost:4200").corsConfigurationSource();
        var response = procesarPreflight(cors, "http://localhost:4200", "POST", "X-Cabecera-No-Autorizada");
        assertEquals(403, response.getStatus());
    }

    @Test
    void metodoTraceNoEstaAutorizado() {
        var cors = seguridadConOrigenes("http://localhost:4200").corsConfigurationSource();
        var response = procesarPreflight(cors, "http://localhost:4200", "TRACE", "authorization");
        assertEquals(403, response.getStatus());
    }

    @Test
    void credencialesSoloConOrigenesExplicitos() {
        var cors = seguridadConOrigenes("http://localhost:4200").corsConfigurationSource();
        var request = new MockHttpServletRequest("GET", "/api/admin/resumen");
        request.setServletPath("/api/admin/resumen");
        CorsConfiguration config = cors.getCorsConfiguration(request);
        assertNotNull(config);
        assertEquals(Boolean.TRUE, config.getAllowCredentials());
        assertFalse(config.getAllowedOrigins().contains("*"));
        assertEquals(3600L, config.getMaxAge());
    }

    private ResponseCookie cookieOAuth(String value, int segundos) {
        var controller = new MercadoPagoCuentaController(mock(MercadoPagoCuentaService.class));
        ResponseCookie cookie = ReflectionTestUtils.invokeMethod(controller, "cookie", value, segundos);
        assertNotNull(cookie);
        return cookie;
    }

    @Test
    void cookieOauthTieneHttpOnlySecureSameSiteYPathLimitado() {
        String header = cookieOAuth("valor-simulado", 600).toString();
        assertTrue(header.startsWith("mp_oauth=valor-simulado"));
        assertTrue(header.contains("HttpOnly"));
        assertTrue(header.contains("Secure"));
        assertTrue(header.contains("SameSite=Lax"));
        assertTrue(header.contains("Path=/api/mercadopago"));
        assertTrue(header.contains("Max-Age=600"));
    }

    @Test
    void cookieOauthSeInvalidaConMaxAgeCero() {
        String header = cookieOAuth("", 0).toString();
        assertTrue(header.startsWith("mp_oauth="));
        assertTrue(header.contains("Max-Age=0"));
        assertTrue(header.contains("HttpOnly"));
        assertTrue(header.contains("Secure"));
    }
}
