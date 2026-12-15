/*
 * Copyright (C) 2026 Anomity (shxora)
 * This file is part of halo-plugin-privacy-image.
 * Source: https://github.com/shxora/halo-plugin-privacy-image
 * Licensed under GPL-3.0. See LICENSE and NOTICE.
 */
package dev.shxora.halo.privacyimage.service;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/**
 * 隐私图片处理：先降到很小尺寸，再模糊/马赛克，最后放大并重新编码。
 *
 * <p>ImageIO 重新编码不会携带原图 EXIF/IPTC 等元数据。</p>
 */
public final class PrivacyImageProcessor {

    private static final int MAX_SOURCE_PIXELS = 80_000_000;
    private static final int MAX_DISPLAY_EDGE = 1600;

    private PrivacyImageProcessor() {
    }

    public record Processed(byte[] bytes, int width, int height) {
    }

    /**
     * Detect the image MIME type from the actual bytes, never from the client declaration.
     * Only safe raster image formats are accepted.
     */
    public static String detectImageContentType(byte[] data) {
        if (data == null || data.length == 0) {
            return null;
        }
        try (ImageInputStream input =
            ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            if (input == null) {
                return null;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                String format = reader.getFormatName();
                if (format == null) {
                    return null;
                }
                return switch (format.toLowerCase(Locale.ROOT)) {
                    case "jpeg", "jpg" -> "image/jpeg";
                    case "png" -> "image/png";
                    case "gif" -> "image/gif";
                    case "bmp" -> "image/bmp";
                    case "webp" -> "image/webp";
                    case "wbmp" -> "image/vnd.wap.wbmp";
                    default -> null;
                };
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    public static Processed process(byte[] original, String blurType, int strength)
        throws IOException {
        BufferedImage source;
        try (ByteArrayInputStream in = new ByteArrayInputStream(original)) {
            source = ImageIO.read(in);
        }
        if (source == null || source.getWidth() <= 0 || source.getHeight() <= 0) {
            throw new IOException("不支持的图片格式");
        }
        long pixels = (long) source.getWidth() * source.getHeight();
        if (pixels > MAX_SOURCE_PIXELS) {
            throw new IOException("图片像素过大");
        }

        int displayWidth = source.getWidth();
        int displayHeight = source.getHeight();
        if (Math.max(displayWidth, displayHeight) > MAX_DISPLAY_EDGE) {
            double scale = MAX_DISPLAY_EDGE / (double) Math.max(displayWidth, displayHeight);
            displayWidth = Math.max(1, (int) Math.round(displayWidth * scale));
            displayHeight = Math.max(1, (int) Math.round(displayHeight * scale));
        }

        String type = normalizeType(blurType);
        int safeStrength = Math.max(20, Math.min(100, strength));

        int smallWidth;
        int smallHeight;
        if ("mosaic".equals(type)) {
            // Mosaic block size in output pixels: 3 px at strength 20, 15 px at 100.
            int blockSize = 3 + (int) Math.round((safeStrength - 20) / 80.0 * 12);
            smallWidth = Math.max(1, (int) Math.ceil(displayWidth / (double) blockSize));
            smallHeight = Math.max(1, (int) Math.ceil(displayHeight / (double) blockSize));
        } else {
            int smallEdge = 64;
            double smallScale = Math.min(1.0, smallEdge / (double) Math.max(displayWidth, displayHeight));
            smallWidth = Math.max(1, (int) Math.round(displayWidth * smallScale));
            smallHeight = Math.max(1, (int) Math.round(displayHeight * smallScale));
        }

        BufferedImage small = new BufferedImage(smallWidth, smallHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D smallGraphics = small.createGraphics();
        try {
            smallGraphics.setColor(java.awt.Color.WHITE);
            smallGraphics.fillRect(0, 0, smallWidth, smallHeight);
            smallGraphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            smallGraphics.drawImage(source, 0, 0, smallWidth, smallHeight, null);
        } finally {
            smallGraphics.dispose();
        }

        BufferedImage blurredSmall = "mosaic".equals(type)
            ? small
            : gaussianBlur(small,
                (int) Math.round((safeStrength - 20) / 80.0 * 3.0));

        BufferedImage output = new BufferedImage(displayWidth, displayHeight,
            BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = output.createGraphics();
        try {
            graphics.setColor(java.awt.Color.WHITE);
            graphics.fillRect(0, 0, displayWidth, displayHeight);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                "mosaic".equals(type)
                    ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR
                    : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(blurredSmall, 0, 0, displayWidth, displayHeight, null);
        } finally {
            graphics.dispose();
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(output, "jpg", out);
        return new Processed(out.toByteArray(), displayWidth, displayHeight);
    }

    private static String normalizeType(String value) {
        if (value != null && "mosaic".equals(value.toLowerCase(Locale.ROOT))) {
            return "mosaic";
        }
        return "gaussian";
    }

    private static BufferedImage gaussianBlur(BufferedImage source, int radius) {
        int size = radius * 2 + 1;
        float sigma = Math.max(1f, radius / 2f);
        float[] data = new float[size * size];
        float sum = 0;
        int index = 0;
        for (int y = -radius; y <= radius; y++) {
            for (int x = -radius; x <= radius; x++) {
                float value = (float) Math.exp(
                    -(x * x + y * y) / (2.0 * sigma * sigma));
                data[index++] = value;
                sum += value;
            }
        }
        for (int i = 0; i < data.length; i++) {
            data[i] /= sum;
        }
        ConvolveOp op = new ConvolveOp(new Kernel(size, size, data),
            ConvolveOp.EDGE_NO_OP, null);
        return op.filter(source, null);
    }
}

