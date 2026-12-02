package com.canchasya.api.service;

import com.canchasya.api.exception.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ArchivoServiceSeguridad12B2Test {

    @TempDir
    Path temporal;

    private ArchivoService servicio(String base) {
        ArchivoService service = new ArchivoService(temporal.toString(), base);
        service.inicializar();
        return service;
    }

    @Test
    void noPermiteEliminarUnaCanchaUsandoRutaDeAvatar() throws Exception {
        ArchivoService service = servicio("");
        Path imagen = temporal.resolve("canchas/foto-ajena.jpg");
        Files.writeString(imagen, "prueba");

        service.eliminarSiEsLocal("/api/media/avatars/../canchas/foto-ajena.jpg");

        assertTrue(Files.exists(imagen), "No se puede borrar un archivo de otra categoría");
    }

    @Test
    void noPermiteEliminarUnArchivoDeLaRaizDelStorage() throws Exception {
        ArchivoService service = servicio("");
        Path archivo = temporal.resolve("archivo-importante.txt");
        Files.writeString(archivo, "prueba");

        service.eliminarSiEsLocal("/api/media/avatars/../archivo-importante.txt");

        assertTrue(Files.exists(archivo));
    }

    @Test
    void rechazaRutaDeOrigenExterno() throws Exception {
        ArchivoService service = servicio("https://somos-futbol.test");
        Path archivo = temporal.resolve("avatars/avatar.jpg");
        Files.writeString(archivo, "prueba");

        service.eliminarSiEsLocal("https://sitio-ajeno.test/api/media/avatars/avatar.jpg");

        assertTrue(Files.exists(archivo));
    }

    @Test
    void eliminaImagenLocalLegitima() throws Exception {
        ArchivoService service = servicio("");
        Path archivo = temporal.resolve("avatars/avatar.jpg");
        Files.writeString(archivo, "prueba");

        service.eliminarSiEsLocal("/api/media/avatars/avatar.jpg");

        assertFalse(Files.exists(archivo));
    }

    @Test
    void eliminaImagenDeUrlAbsolutaConBaseConfigurada() throws Exception {
        ArchivoService service = servicio("https://somos-futbol.test");
        Path archivo = temporal.resolve("canchas/cancha.png");
        Files.writeString(archivo, "prueba");

        service.eliminarSiEsLocal("https://somos-futbol.test/api/media/canchas/cancha.png");

        assertFalse(Files.exists(archivo));
    }

    @Test
    void rechazaNombreDirectorioPadreAlCargar() {
        ArchivoService service = servicio("");

        assertThrows(ApiException.class, () -> service.cargar("avatars", ".."));
        assertThrows(ApiException.class, () -> service.cargar("avatars", "."));
        assertThrows(ApiException.class, () -> service.cargar("avatars", "../canchas/archivo.png"));
    }

    @Test
    void rechazaParametrizacionEnLaUrlParaBorrar() throws Exception {
        ArchivoService service = servicio("");
        Path archivo = temporal.resolve("avatars/avatar.jpg");
        Files.writeString(archivo, "prueba");

        service.eliminarSiEsLocal("/api/media/avatars/avatar.jpg?borrar=true");

        assertTrue(Files.exists(archivo));
    }
}
