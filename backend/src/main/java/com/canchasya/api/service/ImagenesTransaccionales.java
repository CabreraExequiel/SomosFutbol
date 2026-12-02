package com.canchasya.api.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.Objects;

/**
 * Coordina archivos locales con una transaccion de base de datos.
 * Las operaciones de disco NO participan en el commit de MySQL.
 */
final class ImagenesTransaccionales {

    private static final Logger log = LoggerFactory.getLogger(ImagenesTransaccionales.class);

    private ImagenesTransaccionales() {}

    static String guardarReemplazo(ArchivoService archivos, MultipartFile archivo,
                                   String carpeta, String anterior) {
        // Antes de crear un archivo hay que poder registrar su limpieza en caso de rollback.
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()) {
            throw new IllegalStateException("La actualizacion de imagen requiere una transaccion activa");
        }

        String nuevo = archivos.guardarImagen(archivo, carpeta);
        try {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    // La BD ya hace referencia al archivo nuevo: ahora se puede retirar el anterior.
                    if (!Objects.equals(anterior, nuevo)) {
                        eliminarSinInterrumpir(archivos, anterior);
                    }
                }

                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) {
                        // La BD no adopto la nueva URL; no dejar un archivo huerfano.
                        eliminarSinInterrumpir(archivos, nuevo);
                    } else if (status == STATUS_UNKNOWN) {
                        // Resultado incierto: es mas seguro conservar ambos archivos.
                        log.warn("Resultado de transaccion desconocido al sustituir una imagen; se conserva el archivo nuevo");
                    }
                }
            });
        } catch (RuntimeException ex) {
            // Si fallo el registro del callback, eliminar el archivo recien creado.
            eliminarSinInterrumpir(archivos, nuevo);
            throw ex;
        }
        return nuevo;
    }

    private static void eliminarSinInterrumpir(ArchivoService archivos, String url) {
        if (url == null || url.isBlank()) return;
        try {
            archivos.eliminarSiEsLocal(url);
        } catch (RuntimeException ex) {
            // Un error al limpiar el disco NO debe transformar un commit valido en HTTP 500.
            log.warn("No se pudo limpiar un archivo local. Tipo={}", ex.getClass().getSimpleName());
        }
    }
}
