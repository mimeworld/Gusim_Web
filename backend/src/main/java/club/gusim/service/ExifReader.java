package club.gusim.service;

import club.gusim.domain.Photo;
import com.drew.imaging.ImageMetadataReader;
import com.drew.lang.Rational;
import com.drew.metadata.*;
import com.drew.metadata.exif.*;
import java.io.InputStream;
import java.math.*;
import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import org.slf4j.*;

/** Copies the supported EXIF fields. Missing or broken metadata never fails an upload. */
final class ExifReader {
    private static final Logger log = LoggerFactory.getLogger(ExifReader.class);
    private static final DateTimeFormatter EXIF_DATE =
            DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss");
    private static final DateTimeFormatter STORED_DATE =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private ExifReader() {}

    /** Fills the photo and returns its EXIF orientation (1 when absent or invalid). */
    static int read(InputStream input, Photo photo) {
        try (input) {
            Metadata metadata = ImageMetadataReader.readMetadata(input);
            Directory main = metadata.getFirstDirectoryOfType(ExifIFD0Directory.class);
            Directory shot = metadata.getFirstDirectoryOfType(ExifSubIFDDirectory.class);
            if (shot != null) {
                photo.takenAt = parseDate(shot.getString(ExifDirectoryBase.TAG_DATETIME_ORIGINAL));
                photo.lensModel = cleanText(shot.getString(ExifDirectoryBase.TAG_LENS_MODEL), 150);
                photo.focalLength = readDecimal(shot, ExifDirectoryBase.TAG_FOCAL_LENGTH);
                photo.aperture = readDecimal(shot, ExifDirectoryBase.TAG_FNUMBER);
                photo.exposureTime = formatExposure(shot.getRational(ExifDirectoryBase.TAG_EXPOSURE_TIME));
                Integer iso = shot.getInteger(ExifDirectoryBase.TAG_ISO_EQUIVALENT);
                photo.iso = iso != null && iso > 0 ? iso : null;
            }
            if (main == null) return 1;
            photo.cameraMake = cleanText(main.getString(ExifDirectoryBase.TAG_MAKE), 100);
            photo.cameraModel = cleanText(main.getString(ExifDirectoryBase.TAG_MODEL), 100);
            Integer orientation = main.getInteger(ExifDirectoryBase.TAG_ORIENTATION);
            return orientation != null && orientation >= 1 && orientation <= 8 ? orientation : 1;
        } catch (Exception exception) {
            log.debug("EXIF could not be read", exception);
            return 1;
        }
    }

    /** Drops control/format characters and cuts to a column length without splitting a character. */
    static String cleanText(String value, int max) {
        if (value == null) return null;
        // macOS sends file names with decomposed Hangul.
        String clean =
                Normalizer.normalize(value, Normalizer.Form.NFC)
                        .replaceAll("[\\p{Cc}\\p{Cf}]", "")
                        .strip();
        if (clean.length() > max)
            clean =
                    clean.substring(0, Character.isHighSurrogate(clean.charAt(max - 1)) ? max - 1 : max);
        return clean.isEmpty() ? null : clean;
    }

    private static String parseDate(String value) {
        if (value == null) return null;
        try {
            return LocalDateTime.parse(value.strip(), EXIF_DATE).format(STORED_DATE);
        } catch (DateTimeException exception) {
            return null; // Cameras without a set clock write 0000:00:00 00:00:00.
        }
    }

    private static Double readDecimal(Directory directory, int tag) {
        Rational value = directory.getRational(tag);
        if (value == null || !isUsable(value)) return null;
        return BigDecimal.valueOf(value.doubleValue()).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    private static boolean isUsable(Rational value) {
        double number = value.doubleValue();
        return Double.isFinite(number) && number > 0;
    }

    static String formatExposure(Rational value) {
        if (value == null || !isUsable(value)) return null;
        double seconds = value.doubleValue();
        long divisor = Math.round(1 / seconds);
        String shown =
                divisor > 1 && Math.abs(1.0 / divisor - seconds) / seconds < 0.1
                        ? "1/" + divisor
                        : BigDecimal.valueOf(seconds)
                                .setScale(1, RoundingMode.HALF_UP)
                                .stripTrailingZeros()
                                .toPlainString();
        return shown.length() > 20 ? null : shown;
    }
}
