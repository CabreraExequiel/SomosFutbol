package com.canchasya.api.config;

import com.canchasya.api.service.BitacoraService;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class GlobalExceptionHandlerPrivacidad12B2Test {

    private static class Captura implements AutoCloseable {
        final Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
        final ListAppender<ILoggingEvent> eventos = new ListAppender<>();

        Captura() {
            eventos.start();
            logger.addAppender(eventos);
        }

        void comprobarSinExposicion(String secreto) {
            List<ILoggingEvent> registros = eventos.list;
            assertFalse(registros.isEmpty(), "Se esperaba al menos un log del error");
            for (ILoggingEvent e : registros) {
                assertFalse(e.getFormattedMessage().contains(secreto), "El log contiene informacion privada");
                assertNull(e.getThrowableProxy(), "No registrar stack traces en el manejador de errores");
            }
        }

        @Override public void close() {
            logger.detachAppender(eventos);
            eventos.stop();
        }
    }

    @Test
    void integridadNoEscribeCorreoNiTraza() {
        BitacoraService bitacora = mock(BitacoraService.class);
        GlobalExceptionHandler handler = new GlobalExceptionHandler(bitacora);
        String privado = "persona@ejemplo.com";
        try (Captura captura = new Captura()) {
            ResponseEntity<Map<String, String>> respuesta = handler.handleDataIntegrity(
                new DataIntegrityViolationException("SQL duplicado: " + privado));
            assertEquals(HttpStatus.CONFLICT, respuesta.getStatusCode());
            captura.comprobarSinExposicion(privado);
        }
    }

    @Test
    void falloGenericoNoEscribeRutaPrivadaNiMensajeNiTraza() {
        BitacoraService bitacora = mock(BitacoraService.class);
        GlobalExceptionHandler handler = new GlobalExceptionHandler(bitacora);
        String privado = "persona@ejemplo.com";
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/users/" + privado);
        try (Captura captura = new Captura()) {
            ResponseEntity<Map<String, String>> respuesta = handler.handleGeneric(
                new IllegalStateException("token o correo: " + privado), req);
            assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, respuesta.getStatusCode());
            assertEquals("Ocurrió un error interno", respuesta.getBody().get("message"));
            captura.comprobarSinExposicion(privado);
        }
    }

    @Test
    void falloDeBitacoraTampocoEscribeMensajeInterno() {
        BitacoraService bitacora = mock(BitacoraService.class);
        String privado = "secreto-no-registrar-12b2";
        when(bitacora.errorServidor(any(Exception.class), anyString(), isNull(), isNull()))
            .thenThrow(new IllegalStateException(privado));
        GlobalExceptionHandler handler = new GlobalExceptionHandler(bitacora);
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/test");
        try (Captura captura = new Captura()) {
            ResponseEntity<Map<String, String>> respuesta = handler.handleGeneric(
                new RuntimeException("fallo"), req);
            assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, respuesta.getStatusCode());
            captura.comprobarSinExposicion(privado);
        }
    }
}
