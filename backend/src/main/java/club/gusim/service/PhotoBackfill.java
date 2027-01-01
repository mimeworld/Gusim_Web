package club.gusim.service;

import club.gusim.domain.Photo;
import club.gusim.repository.PhotoRepository;
import java.io.IOException;
import java.nio.file.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;
import javax.imageio.*;
import org.slf4j.*;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.stereotype.Component;

/**
 * Completes rows for photos stored before the photos table existed. It runs before the web server
 * accepts requests, so an upload in progress is never mistaken for an unregistered file.
 */
@Component
public class PhotoBackfill implements SmartInitializingSingleton {
    private static final Logger log = LoggerFactory.getLogger(PhotoBackfill.class);
    private final PhotoRepository photos;
    private final UploadService uploads;

    public PhotoBackfill(PhotoRepository photos, UploadService uploads) {
        this.photos = photos;
        this.uploads = uploads;
    }

    @Override
    public void afterSingletonsInstantiated() {
        run();
    }

    public void run() {
        try {
            registerFiles();
            for (Photo photo : photos.findAll()) complete(photo);
        } catch (Exception exception) {
            log.error("Photo records could not be completed; is the photos table migrated?", exception);
        }
    }

    private void registerFiles() throws IOException {
        if (!Files.isDirectory(uploads.getRoot())) return;
        Set<String> known = photos.findAll().stream().map(p -> p.url).collect(Collectors.toSet());
        List<Path> files;
        try (var listing = Files.list(uploads.getRoot())) {
            files = listing.toList();
        }
        for (Path file : files) {
            String url = "/uploads/" + file.getFileName();
            if (known.contains(url) || uploads.resolveFile(url).filter(Files::isRegularFile).isEmpty()) continue;
            try {
                Photo photo = new Photo();
                photo.url = url;
                photo.createdAt =
                        Files.getLastModifiedTime(file).toInstant().truncatedTo(ChronoUnit.MICROS);
                photos.save(photo);
            } catch (IOException | RuntimeException exception) {
                log.warn("Could not register {}", url, exception);
            }
        }
    }

    private void complete(Photo photo) {
        boolean isMeasured = photo.storedSize != null && photo.width != null && photo.height != null;
        if (isMeasured && photo.originalSize != null) return;
        Path file = uploads.resolveFile(photo.url).filter(Files::isRegularFile).orElse(null);
        if (file == null) {
            if (!isMeasured) log.warn("No file for photo {}", photo.url);
            return;
        }
        boolean isChanged = false;
        // Each value is independent: a damaged image still gets its stored size.
        try {
            if (photo.storedSize == null) {
                photo.storedSize = Files.size(file);
                isChanged = true;
            }
            if (photo.originalSize == null) {
                photo.originalSize = UploadService.readLegacyOriginalSize(file);
                isChanged |= photo.originalSize != null;
            }
        } catch (IOException exception) {
            log.warn("Could not read the size of {}", photo.url, exception);
        }
        try {
            if (photo.width == null || photo.height == null) {
                measure(photo, file);
                isChanged = true;
            }
        } catch (IOException | RuntimeException exception) {
            log.warn("Could not read the dimensions of {}", photo.url, exception);
        }
        if (!isChanged) return;
        try {
            photos.save(photo);
        } catch (RuntimeException exception) {
            log.warn("Could not update {}", photo.url, exception);
        }
    }

    /** Reads the header only, without decoding the pixels. */
    private static void measure(Photo photo, Path file) throws IOException {
        try (var stream = ImageIO.createImageInputStream(file.toFile())) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw new IOException("Not an image");
            ImageReader reader = readers.next();
            try {
                reader.setInput(stream);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                photo.width = width;
                photo.height = height;
            } finally {
                reader.dispose();
            }
        }
    }
}
