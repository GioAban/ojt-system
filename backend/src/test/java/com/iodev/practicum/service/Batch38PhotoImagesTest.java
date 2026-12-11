package com.iodev.practicum.service;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 38: ang pagproseso ng profile photo sa server (walang Spring, walang database). Gawa-gawang mga larawan lang.
 */
class Batch38PhotoImagesTest {

    static byte[] image(String format, int w, int h, int type) throws IOException {
        BufferedImage img = new BufferedImage(w, h, type);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(30, 90, 160));
        g.fillRect(0, 0, w, h);
        g.setColor(new Color(240, 200, 40));
        g.fillOval(w / 4, h / 4, w / 2, h / 2);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(img, format, out), format);
        return out.toByteArray();
    }

    static byte[] jpeg(int w, int h) throws IOException {
        return image("jpeg", w, h, BufferedImage.TYPE_INT_RGB);
    }

    /** Isang JPEG na may EXIF (APP1) na may GPS IFD at camera model: gaya ng galing sa phone */
    static byte[] jpegWithExifAndGps(int w, int h) throws IOException {
        byte[] plain = jpeg(w, h);
        ByteBuffer tiff = ByteBuffer.allocate(200).order(ByteOrder.LITTLE_ENDIAN);
        tiff.put(new byte[] {'I', 'I'}).putShort((short) 42).putInt(8);
        // IFD0: Model (0x0110, ASCII) at GPSInfo (0x8825, LONG)
        tiff.putShort((short) 2);
        tiff.putShort((short) 0x0110).putShort((short) 2).putInt(12).putInt(38);
        tiff.putShort((short) 0x8825).putShort((short) 4).putInt(1).putInt(50);
        tiff.putInt(0);
        tiff.position(38).put("B38-CAMERA\0\0".getBytes(StandardCharsets.US_ASCII));
        // GPS IFD: GPSLatitudeRef = "N", at isang marka na hahanapin sa output
        tiff.position(50).putShort((short) 1);
        tiff.putShort((short) 0x0001).putShort((short) 2).putInt(2).put(new byte[] {'N', 0, 0, 0});
        tiff.putInt(0);
        tiff.position(80).put("GPS-16.0335N-120.7461E".getBytes(StandardCharsets.US_ASCII));
        byte[] exifBody = new byte[6 + 110];
        System.arraycopy("Exif\0\0".getBytes(StandardCharsets.US_ASCII), 0, exifBody, 0, 6);
        System.arraycopy(tiff.array(), 0, exifBody, 6, 110);
        int len = exifBody.length + 2;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(plain, 0, 2); // SOI
        out.write(0xFF);
        out.write(0xE1);
        out.write((len >> 8) & 0xFF);
        out.write(len & 0xFF);
        out.write(exifBody);
        out.write(plain, 2, plain.length - 2);
        return out.toByteArray();
    }

    static boolean contains(byte[] haystack, String needle) {
        return new String(haystack, StandardCharsets.ISO_8859_1).contains(needle);
    }

    static String message(Runnable r) {
        ActionException e = assertThrows(ActionException.class, r::run);
        assertEquals(400, e.getStatus());
        return e.getMessage();
    }

    @Test
    void jpegAndPngBecomeA512JpegWithoutExifOrGps() throws IOException {
        byte[] withExif = jpegWithExifAndGps(1024, 1024);
        assertTrue(contains(withExif, "Exif") && contains(withExif, "GPS-16.0335N"), "fixture has EXIF and GPS");

        byte[] out = StudentPhotoImages.toProfileJpeg(withExif);
        assertEquals("jpeg", StudentPhotoImages.kind(out));
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(out));
        assertEquals(512, img.getWidth());
        assertEquals(512, img.getHeight());
        assertFalse(contains(out, "Exif"), "no APP1 Exif");
        assertFalse(contains(out, "GPS-16.0335N"), "no GPS");
        assertFalse(contains(out, "B38-CAMERA"), "no camera model");
        assertTrue(out.length < 200_000, "small: " + out.length);

        byte[] png = StudentPhotoImages.toProfileJpeg(image("png", 300, 300, BufferedImage.TYPE_INT_RGB));
        assertEquals(512, ImageIO.read(new ByteArrayInputStream(png)).getWidth());
    }

    @Test
    void nonSquareIsCentreCroppedAndTransparencyBecomesWhite() throws IOException {
        BufferedImage clear = new BufferedImage(400, 200, BufferedImage.TYPE_INT_ARGB); // lahat transparent
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(clear, "png", bytes);
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(StudentPhotoImages.toProfileJpeg(bytes.toByteArray())));
        assertEquals(512, img.getWidth());
        assertEquals(512, img.getHeight());
        Color c = new Color(img.getRGB(256, 256));
        assertTrue(c.getRed() > 245 && c.getGreen() > 245 && c.getBlue() > 245, "white, not black: " + c);
    }

    @Test
    void theContentDecidesNotTheName() throws IOException {
        assertEquals(StudentPhotoImages.NOT_A_PHOTO, message(() -> StudentPhotoImages.toProfileJpeg(
                "this is a text file renamed photo.jpg".getBytes(StandardCharsets.UTF_8))));
        assertEquals(StudentPhotoImages.NOT_A_PHOTO, message(() -> {
            try { StudentPhotoImages.toProfileJpeg(image("gif", 300, 300, BufferedImage.TYPE_INT_RGB)); }
            catch (IOException e) { throw new IllegalStateException(e); }
        }));
        byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>".getBytes(StandardCharsets.UTF_8);
        assertEquals(StudentPhotoImages.NOT_A_PHOTO, message(() -> StudentPhotoImages.toProfileJpeg(svg)));
        assertEquals(StudentPhotoImages.NOT_A_PHOTO, message(() -> StudentPhotoImages.toProfileJpeg(
                "%PDF-1.7 made-up".getBytes(StandardCharsets.US_ASCII))));
        // WebP ("RIFF....WEBP"): sa browser ito ginagawang JPEG, hindi tinatanggap nang diretso
        assertEquals(StudentPhotoImages.NOT_A_PHOTO, message(() -> StudentPhotoImages.toProfileJpeg(
                "RIFF\0\0\0\0WEBPVP8 made-up".getBytes(StandardCharsets.US_ASCII))));
        assertEquals(StudentPhotoImages.NOT_A_PHOTO, message(() -> StudentPhotoImages.toProfileJpeg(new byte[0])));
        // JPEG ang simula pero sira ang laman
        byte[] broken = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3, 4, 5};
        assertEquals(StudentPhotoImages.UNREADABLE, message(() -> StudentPhotoImages.toProfileJpeg(broken)));
    }

    @Test
    void sizeLimits() throws IOException {
        byte[] tooSmall = jpeg(100, 300);
        assertEquals(StudentPhotoImages.TOO_SMALL, message(() -> StudentPhotoImages.toProfileJpeg(tooSmall)));
        byte[] tooWide = image("png", 4097, 130, BufferedImage.TYPE_BYTE_BINARY); // maliit na file, malaking sukat
        assertEquals(StudentPhotoImages.TOO_BIG_SIDE, message(() -> StudentPhotoImages.toProfileJpeg(tooWide)));
        byte[] tooMany = new byte[StudentPhotoImages.MAX_BYTES + 1];
        System.arraycopy(jpeg(200, 200), 0, tooMany, 0, 3);
        assertEquals(StudentPhotoImages.TOO_LARGE, message(() -> StudentPhotoImages.toProfileJpeg(tooMany)));
        // Ang hangganan: eksaktong 4096 at 128 ay tanggap
        assertEquals(512, ImageIO.read(new ByteArrayInputStream(StudentPhotoImages.toProfileJpeg(
                image("png", 4096, 128, BufferedImage.TYPE_BYTE_BINARY)))).getWidth());
    }
}
