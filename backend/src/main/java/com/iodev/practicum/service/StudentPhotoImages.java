package com.iodev.practicum.service;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

/**
 * Batch 38: ang pagproseso ng profile photo sa server. Hindi kailanman iniimbak ang file mula sa browser: binabasa ang
 * totoong laman (magic bytes, JPEG o PNG lang), sinusuri ang laki BAGO i-decode (walang decompression bomb), saka
 * ginagawang bagong 512×512 na JPEG mula sa mga pixel lang. Kaya walang EXIF, GPS, camera o ICC na naiiwan.
 * Plain Java ImageIO; walang bagong dependency (ang WebP at HEIC ay nagiging JPEG na sa browser, sa crop).
 */
public final class StudentPhotoImages {

    /** Ang pinakamalaking upload (ang na-crop at pinaliit na ng browser, hindi ang orihinal mula sa phone) */
    public static final int MAX_BYTES = 5 * 1024 * 1024;
    public static final int MAX_SIDE = 4096;
    public static final int MIN_SIDE = 128;
    public static final int SIZE = 512;
    static final float QUALITY = 0.85f;

    public static final String NOT_A_PHOTO = "Choose a JPG or PNG photo.";
    public static final String TOO_LARGE = "The photo is too large. Choose a smaller one (up to 5 MB).";
    public static final String TOO_BIG_SIDE = "The photo is too large. Use one up to 4096 pixels on each side.";
    public static final String TOO_SMALL = "The photo is too small. Use one at least 128 pixels on each side.";
    public static final String UNREADABLE = "Couldn't read this photo. Choose another one.";

    private StudentPhotoImages() {}

    /** "jpeg", "png" o null, ayon sa unang mga byte (hindi ang pangalan o ang content type) */
    static String kind(byte[] b) {
        if (b == null) return null;
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return "jpeg";
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
        if (b.length < png.length) return null;
        for (int i = 0; i < png.length; i++) if (b[i] != png[i]) return null;
        return "png";
    }

    /** @return bagong 512×512 na JPEG; ActionException(400) kapag hindi tanggap */
    public static byte[] toProfileJpeg(byte[] upload) {
        if (upload == null || upload.length == 0) throw ActionException.bad(NOT_A_PHOTO);
        if (upload.length > MAX_BYTES) throw ActionException.bad(TOO_LARGE);
        String kind = kind(upload);
        if (kind == null) throw ActionException.bad(NOT_A_PHOTO);
        BufferedImage source = read(upload, kind);
        return writeJpeg(square(source));
    }

    private static BufferedImage read(byte[] upload, String kind) {
        Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName(kind);
        if (!readers.hasNext()) throw ActionException.bad(NOT_A_PHOTO);
        ImageReader reader = readers.next();
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(upload))) {
            reader.setInput(in, true, true); // walang metadata na binabasa
            int w = reader.getWidth(0);
            int h = reader.getHeight(0);
            if (w > MAX_SIDE || h > MAX_SIDE) throw ActionException.bad(TOO_BIG_SIDE);
            if (w < MIN_SIDE || h < MIN_SIDE) throw ActionException.bad(TOO_SMALL);
            BufferedImage img = reader.read(0);
            if (img == null) throw ActionException.bad(UNREADABLE);
            return img;
        } catch (ActionException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw ActionException.bad(UNREADABLE);
        } finally {
            reader.dispose();
        }
    }

    /** Gitnang parisukat, pinaliit sa 512×512 sa puting background (ang transparent na PNG ay hindi nagiging itim) */
    static BufferedImage square(BufferedImage src) {
        int side = Math.min(src.getWidth(), src.getHeight());
        BufferedImage img = src.getSubimage((src.getWidth() - side) / 2, (src.getHeight() - side) / 2, side, side);
        // Paliitin nang paunti-unti (kalahati bawat hakbang) para hindi magaspang
        while (side / 2 >= SIZE) {
            side /= 2;
            img = draw(img, side, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        }
        return draw(img, SIZE, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    }

    private static BufferedImage draw(BufferedImage src, int side, Object interpolation) {
        BufferedImage out = new BufferedImage(side, side, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, interpolation);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, side, side);
            g.drawImage(src, 0, 0, side, side, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    private static byte[] writeJpeg(BufferedImage img) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(96 * 1024);
        try (ImageOutputStream out = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(out);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(QUALITY);
            writer.write(null, new IIOImage(img, null, null), param); // walang metadata: pixels lang
        } catch (IOException e) {
            throw new IllegalStateException("Couldn't encode the photo.", e);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }
}
