package com.canchasya.api.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ImagenesTransaccionales12B3BTest {

    private final ArchivoService archivos = mock(ArchivoService.class);
    private final MultipartFile imagen = new MockMultipartFile("archivo", "foto.png", "image/png", new byte[]{1, 2, 3});
    private final String anterior = "/api/media/avatars/anterior.jpg";
    private final String nueva = "/api/media/avatars/nueva.png";

    @BeforeEach
    void iniciarTransaccionSimulada() {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
    }

    @AfterEach
    void limpiarContexto() {
        TransactionSynchronizationManager.clear();
    }

    private List<TransactionSynchronization> callbacks() {
        return TransactionSynchronizationManager.getSynchronizations();
    }

    @Test
    void commitEliminaAnteriorSoloDespuesDeConfirmar() {
        when(archivos.guardarImagen(imagen, "avatars")).thenReturn(nueva);
        assertEquals(nueva, ImagenesTransaccionales.guardarReemplazo(archivos, imagen, "avatars", anterior));
        verify(archivos, never()).eliminarSiEsLocal(anyString());
        assertEquals(1, callbacks().size());

        callbacks().get(0).afterCommit();
        callbacks().get(0).afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
        verify(archivos).eliminarSiEsLocal(anterior);
        verify(archivos, never()).eliminarSiEsLocal(nueva);
    }

    @Test
    void rollbackConservaAnteriorYEliminaNueva() {
        when(archivos.guardarImagen(imagen, "avatars")).thenReturn(nueva);
        ImagenesTransaccionales.guardarReemplazo(archivos, imagen, "avatars", anterior);
        callbacks().get(0).afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
        verify(archivos).eliminarSiEsLocal(nueva);
        verify(archivos, never()).eliminarSiEsLocal(anterior);
    }

    @Test
    void resultadoDesconocidoConservaAmbasFotos() {
        when(archivos.guardarImagen(imagen, "avatars")).thenReturn(nueva);
        ImagenesTransaccionales.guardarReemplazo(archivos, imagen, "avatars", anterior);
        callbacks().get(0).afterCompletion(TransactionSynchronization.STATUS_UNKNOWN);
        verify(archivos, never()).eliminarSiEsLocal(anyString());
    }

    @Test
    void sinTransaccionActivaNoGuardaEnDisco() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
        assertThrows(IllegalStateException.class,
                () -> ImagenesTransaccionales.guardarReemplazo(archivos, imagen, "avatars", anterior));
        verifyNoInteractions(archivos);
    }

    @Test
    void sinSincronizacionNoGuardaEnDisco() {
        TransactionSynchronizationManager.clearSynchronization();
        assertThrows(IllegalStateException.class,
                () -> ImagenesTransaccionales.guardarReemplazo(archivos, imagen, "avatars", anterior));
        verifyNoInteractions(archivos);
    }

    @Test
    void falloAlGuardarNoRegistraCallbacks() {
        when(archivos.guardarImagen(imagen, "avatars")).thenThrow(new IllegalArgumentException("falla simulada"));
        assertThrows(IllegalArgumentException.class,
                () -> ImagenesTransaccionales.guardarReemplazo(archivos, imagen, "avatars", anterior));
        assertTrue(callbacks().isEmpty());
        verify(archivos, never()).eliminarSiEsLocal(anyString());
    }

    @Test
    void errorAlRegistrarCallbackLimpiaImagenNueva() {
        when(archivos.guardarImagen(imagen, "avatars")).thenAnswer(inv -> {
            TransactionSynchronizationManager.clearSynchronization();
            return nueva;
        });
        assertThrows(IllegalStateException.class,
                () -> ImagenesTransaccionales.guardarReemplazo(archivos, imagen, "avatars", anterior));
        verify(archivos).eliminarSiEsLocal(nueva);
        verify(archivos, never()).eliminarSiEsLocal(anterior);
    }

    @Test
    void sinFotoAnteriorNoIntentaEliminarNingunaAlConfirmar() {
        when(archivos.guardarImagen(imagen, "avatars")).thenReturn(nueva);
        ImagenesTransaccionales.guardarReemplazo(archivos, imagen, "avatars", null);
        callbacks().get(0).afterCommit();
        callbacks().get(0).afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
        verify(archivos, never()).eliminarSiEsLocal(anyString());
    }

    @Test
    void errorAlEliminarFotoAnteriorNoInterrumpeCommit() {
        when(archivos.guardarImagen(imagen, "avatars")).thenReturn(nueva);
        doThrow(new IllegalStateException("disco simulado")).when(archivos).eliminarSiEsLocal(anterior);
        ImagenesTransaccionales.guardarReemplazo(archivos, imagen, "avatars", anterior);
        assertDoesNotThrow(() -> callbacks().get(0).afterCommit());
    }

    @Test
    void tambienFuncionaConCarpetaDeCanchas() {
        String anteriorCancha = "/api/media/canchas/vieja.jpg";
        String nuevaCancha = "/api/media/canchas/nueva.jpg";
        when(archivos.guardarImagen(imagen, "canchas")).thenReturn(nuevaCancha);
        assertEquals(nuevaCancha, ImagenesTransaccionales.guardarReemplazo(archivos, imagen, "canchas", anteriorCancha));
        callbacks().get(0).afterCommit();
        verify(archivos).eliminarSiEsLocal(anteriorCancha);
    }
}
