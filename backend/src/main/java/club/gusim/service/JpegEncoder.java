package club.gusim.service;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import javax.imageio.*;
import javax.imageio.stream.ImageOutputStream;

/** Pixel work for stored photos: orientation, optional downscaling and JPG compression. */
final class JpegEncoder {
    private JpegEncoder() {}

    static BufferedImage prepare(BufferedImage source, int orientation, int maxEdge) {
        int w = source.getWidth(), h = source.getHeight();
        boolean isSwapped = orientation >= 5;
        BufferedImage upright =
                new BufferedImage(isSwapped ? h : w, isSwapped ? w : h, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = upright.createGraphics();
        graphics.setColor(Color.WHITE); // Transparent PNG areas become white.
        graphics.fillRect(0, 0, upright.getWidth(), upright.getHeight());
        graphics.drawImage(source, createTransform(orientation, w, h), null);
        graphics.dispose();
        return shrink(upright, maxEdge);
    }

    private static AffineTransform createTransform(int orientation, int w, int h) {
        return switch (orientation) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0);
            case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, h);
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
            case 6 -> new AffineTransform(0, 1, -1, 0, h, 0);
            case 7 -> new AffineTransform(0, -1, -1, 0, h, w);
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, w);
            default -> new AffineTransform();
        };
    }

    private static BufferedImage shrink(BufferedImage image, int maxEdge) {
        int edge = Math.max(image.getWidth(), image.getHeight());
        if (maxEdge <= 0 || edge <= maxEdge) return image;
        double scale = (double) maxEdge / edge;
        int targetWidth = Math.max(1, (int) Math.round(image.getWidth() * scale));
        int targetHeight = Math.max(1, (int) Math.round(image.getHeight() * scale));
        // Halving step by step avoids the aliasing of one large bilinear reduction.
        while (image.getWidth() > targetWidth || image.getHeight() > targetHeight)
            image =
                    resize(
                            image,
                            Math.max(targetWidth, image.getWidth() / 2),
                            Math.max(targetHeight, image.getHeight() / 2));
        return image;
    }

    private static BufferedImage resize(BufferedImage image, int width, int height) {
        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = result.createGraphics();
        graphics.setRenderingHint(
                RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(image, 0, 0, width, height, null);
        graphics.dispose();
        return result;
    }

    static void write(BufferedImage image, Path target, float quality) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (ImageOutputStream output = ImageIO.createImageOutputStream(target.toFile())) {
            if (output == null) throw new IOException("Cannot open " + target);
            ImageWriteParam options = writer.getDefaultWriteParam();
            options.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            options.setCompressionQuality(quality);
            writer.setOutput(output);
            writer.write(null, new IIOImage(image, null, null), options);
        } finally {
            writer.dispose();
        }
    }
}
