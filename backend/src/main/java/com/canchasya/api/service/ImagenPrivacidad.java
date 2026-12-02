package com.canchasya.api.service;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Locale;

/**
 * Vuelve a codificar las fotografias a partir de sus pixeles, sin copiar EXIF,
 * XMP, comentarios, tEXt, GPS ni otros metadatos del archivo subido.
 * No utiliza bibliotecas externas y conserva la orientacion EXIF habitual de JPEG.
 */
final class ImagenPrivacidad {
    private ImagenPrivacidad() {}

    static byte[] limpiar(byte[] datos, String extension, int dimensionMaxima,
                          long pixelesMaximos, long bytesMaximos) throws IOException {
        final String formato = switch (extension) {
            case ".jpg" -> "JPEG";
            case ".png" -> "PNG";
            default -> throw new IllegalArgumentException("Formato de imagen no permitido");
        };

        BufferedImage original;
        try (ImageInputStream entrada = ImageIO.createImageInputStream(new ByteArrayInputStream(datos))) {
            if (entrada == null) throw new IllegalArgumentException("La imagen no es valida");
            Iterator<ImageReader> lectores = ImageIO.getImageReaders(entrada);
            if (!lectores.hasNext()) throw new IllegalArgumentException("La imagen no es valida");
            ImageReader lector = lectores.next();
            try {
                lector.setInput(entrada, true, true);
                String formatoDetectado = lector.getFormatName().toUpperCase(Locale.ROOT);
                if (!formato.equals(formatoDetectado) && !("JPEG".equals(formato) && "JPG".equals(formatoDetectado))) {
                    throw new IllegalArgumentException("El contenido no coincide con el formato indicado");
                }
                int ancho = lector.getWidth(0);
                int alto = lector.getHeight(0);
                if (ancho < 1 || alto < 1 || ancho > dimensionMaxima || alto > dimensionMaxima
                        || (long) ancho * alto > pixelesMaximos) {
                    throw new IllegalArgumentException("La imagen es demasiado grande; reduci su resolucion");
                }
                try {
                    original = lector.read(0);
                } catch (javax.imageio.IIOException ex) {
                    throw new IllegalArgumentException("La imagen no es valida", ex);
                }
                if (original == null) throw new IllegalArgumentException("La imagen no es valida");
            } finally {
                lector.dispose();
            }
        }

        int orientacion = ".jpg".equals(extension) ? orientacionExif(datos) : 1;
        BufferedImage normalizada = transformar(original, orientacion, "PNG".equals(formato));
        try (ByteArrayOutputStream salida = new ByteArrayOutputStream();
             MemoryCacheImageOutputStream imagenSalida = new MemoryCacheImageOutputStream(salida)) {
            Iterator<ImageWriter> escritores = ImageIO.getImageWritersByFormatName(formato);
            if (!escritores.hasNext()) throw new IOException("No hay codificador de " + formato);
            ImageWriter escritor = escritores.next();
            try {
                escritor.setOutput(imagenSalida);
                ImageWriteParam opciones = escritor.getDefaultWriteParam();
                if ("JPEG".equals(formato) && opciones.canWriteCompressed()) {
                    opciones.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    opciones.setCompressionQuality(0.88f);
                }
                // El tercer parametro es null: NO transferir metadatos del archivo subido.
                escritor.write(null, new IIOImage(normalizada, null, null), opciones);
                imagenSalida.flush();
            } finally {
                escritor.dispose();
            }
            byte[] resultado = salida.toByteArray();
            if (resultado.length == 0 || resultado.length > bytesMaximos) {
                throw new IllegalArgumentException("La imagen procesada supera los 5 MB; reduci su tamano");
            }
            return resultado;
        }
    }

    private static BufferedImage transformar(BufferedImage original, int orientacion, boolean png) {
        int ancho = original.getWidth(), alto = original.getHeight();
        boolean intercambiar = orientacion >= 5 && orientacion <= 8;
        int anchoFinal = intercambiar ? alto : ancho;
        int altoFinal = intercambiar ? ancho : alto;
        BufferedImage finalImg = new BufferedImage(anchoFinal, altoFinal,
                png && original.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D g = finalImg.createGraphics();
        try {
            g.setComposite(AlphaComposite.Src);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            AffineTransform t = switch (orientacion) {
                case 2 -> new AffineTransform(-1, 0, 0, 1, ancho, 0);
                case 3 -> new AffineTransform(-1, 0, 0, -1, ancho, alto);
                case 4 -> new AffineTransform(1, 0, 0, -1, 0, alto);
                case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
                case 6 -> new AffineTransform(0, 1, -1, 0, alto, 0);
                case 7 -> new AffineTransform(0, -1, -1, 0, alto, ancho);
                case 8 -> new AffineTransform(0, -1, 1, 0, 0, ancho);
                default -> new AffineTransform();
            };
            g.drawImage(original, t, null);
        } finally {
            g.dispose();
        }
        return finalImg;
    }

    /** Extrae solo el tag de orientacion 0x0112. El resto de EXIF nunca se copia. */
    static int orientacionExif(byte[] datos) {
        if (datos.length < 4 || (datos[0] & 255) != 0xff || (datos[1] & 255) != 0xd8) return 1;
        int p = 2;
        while (p + 4 <= datos.length) {
            if ((datos[p] & 255) != 0xff) break;
            int marcador = datos[p + 1] & 255;
            if (marcador == 0xff) { p++; continue; }
            if (marcador == 0xda || marcador == 0xd9) break;
            if (marcador == 0x01 || marcador >= 0xd0 && marcador <= 0xd7 || marcador == 0xd8) {
                p += 2;
                continue;
            }
            int largo = u16be(datos, p + 2);
            if (largo < 2 || p + 2L + largo > datos.length) break;
            int inicio = p + 4, fin = p + 2 + largo;
            if (marcador == 0xe1 && inicio + 6 <= fin
                    && datos[inicio] == 'E' && datos[inicio + 1] == 'x'
                    && datos[inicio + 2] == 'i' && datos[inicio + 3] == 'f'
                    && datos[inicio + 4] == 0 && datos[inicio + 5] == 0) {
                int o = leerOrientacionTiff(datos, inicio + 6, fin);
                if (o != 1) return o;
            }
            p = fin;
        }
        return 1;
    }

    private static int leerOrientacionTiff(byte[] b, int tiff, int fin) {
        if (tiff + 8 > fin) return 1;
        boolean little;
        if (b[tiff] == 'I' && b[tiff + 1] == 'I') little = true;
        else if (b[tiff] == 'M' && b[tiff + 1] == 'M') little = false;
        else return 1;
        if (u16(b, tiff + 2, little) != 42) return 1;
        long desplazamiento = u32(b, tiff + 4, little);
        if (desplazamiento < 8 || desplazamiento > fin - tiff - 2L) return 1;
        int ifd = tiff + (int) desplazamiento;
        int entradas = u16(b, ifd, little);
        for (int i = 0; i < entradas; i++) {
            long inicio = (long) ifd + 2L + 12L * i;
            if (inicio + 12 > fin) break;
            int e = (int) inicio;
            if (u16(b, e, little) == 0x0112 && u16(b, e + 2, little) == 3
                    && u32(b, e + 4, little) == 1) {
                int valor = u16(b, e + 8, little);
                return valor >= 1 && valor <= 8 ? valor : 1;
            }
        }
        return 1;
    }

    private static int u16be(byte[] b, int p) {
        return (b[p] & 255) << 8 | b[p + 1] & 255;
    }

    private static int u16(byte[] b, int p, boolean le) {
        return le ? (b[p] & 255) | (b[p + 1] & 255) << 8 : u16be(b, p);
    }

    private static long u32(byte[] b, int p, boolean le) {
        if (le) return (b[p] & 255L) | (b[p + 1] & 255L) << 8
                | (b[p + 2] & 255L) << 16 | (b[p + 3] & 255L) << 24;
        return (b[p] & 255L) << 24 | (b[p + 1] & 255L) << 16
                | (b[p + 2] & 255L) << 8 | (b[p + 3] & 255L);
    }
}
