package club.gusim;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;

/** Builds camera-like JPGs: left half red, right half blue, with a hand-written EXIF block. */
final class ExifJpeg {
    static final String GPS_MARKER = "GPSMARK";

    private ExifJpeg() {}

    private record Entry(int tag, int type, int count, byte[] data) {}

    private static byte[] toShorts(int value) {
        return ByteBuffer.allocate(2).putShort((short) value).array();
    }

    private static byte[] toInts(int... values) {
        ByteBuffer buffer = ByteBuffer.allocate(values.length * 4);
        for (int value : values) buffer.putInt(value);
        return buffer.array();
    }

    private static Entry createAscii(int tag, String text) {
        byte[] data = (text + "\0").getBytes(StandardCharsets.US_ASCII);
        return new Entry(tag, 2, data.length, data);
    }

    private static Entry createRational(int tag, int numerator, int denominator) {
        return new Entry(tag, 5, 1, toInts(numerator, denominator));
    }

    private static int measure(List<Entry> entries) {
        int size = 2 + entries.size() * 12 + 4;
        for (Entry entry : entries)
            if (entry.data.length > 4) size += entry.data.length + entry.data.length % 2;
        return size;
    }

    private static void writeDirectory(ByteBuffer out, List<Entry> entries) {
        int extra = out.position() + 2 + entries.size() * 12 + 4;
        out.putShort((short) entries.size());
        for (Entry entry : entries) {
            out.putShort((short) entry.tag).putShort((short) entry.type).putInt(entry.count);
            if (entry.data.length <= 4) {
                out.put(Arrays.copyOf(entry.data, 4));
            } else {
                out.putInt(extra);
                for (int i = 0; i < entry.data.length; i++) out.put(extra + i, entry.data[i]);
                extra += entry.data.length + entry.data.length % 2;
            }
        }
        out.putInt(0);
        out.position(extra);
    }

    static byte[] createTiff(int orientation, String model) {
        List<Entry> shot =
                List.of(
                        createRational(0x829A, 10, 2500),
                        createRational(0x829D, 28, 10),
                        new Entry(0x8827, 3, 1, toShorts(400)),
                        createAscii(0x9003, "2026:12:25 14:03:22"),
                        createRational(0x920A, 50, 1),
                        createAscii(0xA434, "FE 50mm F2.8"));
        List<Entry> gps = List.of(createAscii(0x0012, GPS_MARKER));
        List<Entry> main = new ArrayList<>();
        main.add(createAscii(0x010F, "Sony"));
        main.add(createAscii(0x0110, model));
        main.add(new Entry(0x0112, 3, 1, toShorts(orientation)));
        int mainSize = measure(main) + 24; // Two pointer entries follow.
        main.add(new Entry(0x8769, 4, 1, toInts(8 + mainSize)));
        main.add(new Entry(0x8825, 4, 1, toInts(8 + mainSize + measure(shot))));
        ByteBuffer out = ByteBuffer.allocate(8 + mainSize + measure(shot) + measure(gps));
        out.put((byte) 'M').put((byte) 'M').putShort((short) 42).putInt(8);
        writeDirectory(out, main);
        writeDirectory(out, shot);
        writeDirectory(out, gps);
        return out.array();
    }

    static byte[] createPlain(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.RED);
        graphics.fillRect(0, 0, width / 2, height);
        graphics.setColor(Color.BLUE);
        graphics.fillRect(width / 2, 0, width - width / 2, height);
        graphics.dispose();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", bytes);
        return bytes.toByteArray();
    }

    static byte[] createWithExif(int width, int height, byte[] tiff) throws Exception {
        byte[] jpeg = createPlain(width, height);
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        // Keep the JFIF header directly behind the start marker, as its specification requires.
        int header = 4 + ((jpeg[4] & 0xFF) << 8 | jpeg[5] & 0xFF);
        result.write(jpeg, 0, header);
        result.write(
                ByteBuffer.allocate(10)
                        .putShort((short) 0xFFE1)
                        .putShort((short) (2 + 6 + tiff.length))
                        .put(new byte[] {'E', 'x', 'i', 'f', 0, 0})
                        .array());
        result.write(tiff);
        result.write(jpeg, header, jpeg.length - header);
        return result.toByteArray();
    }
}
