package com.canchasya.api.config;

import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;

import java.lang.reflect.Method;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GlobalExceptionHandlerAsync12C3DTest {

    @Test
    void desconexionNoEscribeOtraRespuesta() {
        GlobalExceptionHandler handler =
                mock(GlobalExceptionHandler.class, CALLS_REAL_METHODS);

        AsyncRequestNotUsableException error =
                mock(AsyncRequestNotUsableException.class);

        HttpServletResponse response =
                mock(HttpServletResponse.class);

        assertDoesNotThrow(() ->
                handler.handleAsyncResponseNotUsable(error, response));

        verifyNoInteractions(response);
    }

    @Test
    void existeManejadorEspecificoParaDesconexion() throws Exception {
        Method metodo = GlobalExceptionHandler.class.getDeclaredMethod(
                "handleAsyncResponseNotUsable",
                AsyncRequestNotUsableException.class,
                HttpServletResponse.class
        );

        ExceptionHandler anotacion =
                metodo.getAnnotation(ExceptionHandler.class);

        assertNotNull(anotacion);

        assertTrue(Arrays.asList(anotacion.value())
                .contains(AsyncRequestNotUsableException.class));

        assertEquals(void.class, metodo.getReturnType());
    }
}
