package com.canchasya.api.service;

import com.canchasya.api.exception.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.*;

class ImagenPrivacidad12B3Test {
    @TempDir Path temporal;

    private static byte[] imagenOriginal(String formato, int w, int h, boolean transparente) throws Exception {
        BufferedImage img = new BufferedImage(w, h,
                transparente ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int rgb = (x < w / 2 ? Color.RED : Color.BLUE).getRGB();
            img.setRGB(x, y, transparente && x == 0 ? 0x00000000 : rgb);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(img, formato, out));
        return out.toByteArray();
    }

    private static byte[] jpegConExifYGps(byte[] jpeg) throws Exception {
        // Exif little-endian con tag Orientation=6 (camara de celular girada)
        // y etiqueta GPS de prueba para comprobar que no se copia al nuevo archivo.
        ByteArrayOutputStream exif = new ByteArrayOutputStream();
        exif.write(new byte[]{'E','x','i','f',0,0,'I','I',42,0,8,0,0,0,1,0,
                0x12,0x01,3,0,1,0,0,0,6,0,0,0,0,0,0,0});
        exif.write("GPS_PRIVATE_MARKER_12B3".getBytes(StandardCharsets.US_ASCII));
        byte[] payload = exif.toByteArray();
        int length = payload.length + 2;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2);
        out.write(0xff); out.write(0xe1);
        out.write(length >>> 8); out.write(length & 255);
        out.write(payload);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    private static byte[] pngConTexto(byte[] png, String texto) throws Exception {
        byte[] etiqueta = ("Comment\\0" + texto).replace("\\0", "\u0000").getBytes(StandardCharsets.ISO_8859_1);
        byte[] tipo = "tEXt".getBytes(StandardCharsets.US_ASCII);
        CRC32 crc = new CRC32();
        crc.update(tipo); crc.update(etiqueta);
        long c = crc.getValue();
        ByteArrayOutputStream chunk = new ByteArrayOutputStream();
        int n = etiqueta.length;
        chunk.write(new byte[]{(byte)(n>>>24),(byte)(n>>>16),(byte)(n>>>8),(byte)n});
        chunk.write(tipo);chunk.write(etiqueta);
        chunk.write(new byte[]{(byte)(c>>>24),(byte)(c>>>16),(byte)(c>>>8),(byte)c});
        // PNG: firma (8) + IHDR (25), insertar despues de IHDR.
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(png,0,33);out.write(chunk.toByteArray());out.write(png,33,png.length-33);
        return out.toByteArray();
    }

    private static boolean contiene(byte[] bytes, String valor) {
        byte[] buscar = valor.getBytes(StandardCharsets.US_ASCII);
        for (int i = 0; i <= bytes.length - buscar.length; i++) {
            boolean igual = true;
            for (int j = 0; j < buscar.length; j++) if (bytes[i+j] != buscar[j]) {igual = false;break;}
            if (igual) return true;
        }
        return false;
    }

    @Test void eliminaExifYGpsDeJpeg() throws Exception {
        byte[] jpeg = jpegConExifYGps(imagenOriginal("jpg",8,4,false));
        assertTrue(contiene(jpeg,"Exif"));
        byte[] resultado = ImagenPrivacidad.limpiar(jpeg,".jpg",8000,20_000_000L,5_242_880);
        assertFalse(contiene(resultado,"Exif"));
        assertFalse(contiene(resultado,"GPS_PRIVATE_MARKER_12B3"));
        assertNotNull(ImageIO.read(new java.io.ByteArrayInputStream(resultado)));
    }

    @Test void respetaOrientacionExifDeCamara() throws Exception {
        byte[] jpeg = jpegConExifYGps(imagenOriginal("jpg",8,4,false));
        assertEquals(6,ImagenPrivacidad.orientacionExif(jpeg));
        byte[] resultado = ImagenPrivacidad.limpiar(jpeg,".jpg",8000,20_000_000L,5_242_880);
        BufferedImage img = ImageIO.read(new java.io.ByteArrayInputStream(resultado));
        assertEquals(4,img.getWidth());
        assertEquals(8,img.getHeight());
        assertEquals(1,ImagenPrivacidad.orientacionExif(resultado));
    }

    @Test void eliminaTextoPngYConservaTransparencia() throws Exception {
        byte[] png = pngConTexto(imagenOriginal("png",4,4,true),"GPS_PRIVATE_MARKER_12B3");
        assertTrue(contiene(png,"GPS_PRIVATE_MARKER_12B3"));
        byte[] resultado = ImagenPrivacidad.limpiar(png,".png",8000,20_000_000L,5_242_880);
        assertFalse(contiene(resultado,"GPS_PRIVATE_MARKER_12B3"));
        assertFalse(contiene(resultado,"tEXt"));
        BufferedImage img = ImageIO.read(new java.io.ByteArrayInputStream(resultado));
        assertEquals(0,(img.getRGB(0,0)>>>24) & 255);
    }

    @Test void rechazaArchivoConCabeceraFalsa() {
        byte[] falso = new byte[]{(byte)0xff,(byte)0xd8,(byte)0xff,1,2,3,4,5};
        assertThrows(Exception.class, () -> ImagenPrivacidad.limpiar(falso,".jpg",8000,20_000_000L,5_242_880));
    }

    @Test void rechazaFormatoQueNoCoincideConLosBytes() throws Exception {
        byte[] png = imagenOriginal("png",4,4,false);
        assertThrows(IllegalArgumentException.class,
                () -> ImagenPrivacidad.limpiar(png,".jpg",8000,20_000_000L,5_242_880));
    }

    @Test void rechazaDimensionesFueraDelLimiteAntesDeDecodificar() throws Exception {
        byte[] png = imagenOriginal("png",8,4,false);
        assertThrows(IllegalArgumentException.class,
                () -> ImagenPrivacidad.limpiar(png,".png",7,20_000_000L,5_242_880));
    }

    @Test void rechazaImagenProcesadaSiSuperaLimiteDeTamano() throws Exception {
        byte[] png = imagenOriginal("png",8,8,false);
        assertThrows(IllegalArgumentException.class,
                () -> ImagenPrivacidad.limpiar(png,".png",8000,20_000_000L,8));
    }

    @Test void archivoServicePersisteImagenNuevaSinExif() throws Exception {
        ArchivoService svc = new ArchivoService(temporal.toString(),"");
        svc.inicializar();
        byte[] jpg = jpegConExifYGps(imagenOriginal("jpg",8,4,false));
        MockMultipartFile archivo = new MockMultipartFile("archivo", "mi_foto.jpg", "image/jpeg", jpg);
        String url = svc.guardarImagen(archivo,"avatars");
        assertTrue(url.startsWith("/api/media/avatars/"));
        byte[] guardada = Files.readAllBytes(temporal.resolve("avatars").resolve(Path.of(url).getFileName()));
        assertFalse(contiene(guardada,"Exif"));
        assertFalse(contiene(guardada,"GPS_PRIVATE_MARKER_12B3"));
    }

    @Test void archivoServiceRechazaContenidoFalsoSinCrearArchivo() throws Exception {
        ArchivoService svc = new ArchivoService(temporal.toString(),"");
        svc.inicializar();
        byte[] falso = new byte[]{(byte)0xff,(byte)0xd8,(byte)0xff,0,0};
        MockMultipartFile archivo = new MockMultipartFile("archivo","foto.jpg","image/jpeg",falso);
        assertThrows(Exception.class,()->svc.guardarImagen(archivo,"canchas"));
        try (var items = Files.list(temporal.resolve("canchas"))) { assertEquals(0,items.count()); }
    }
}
