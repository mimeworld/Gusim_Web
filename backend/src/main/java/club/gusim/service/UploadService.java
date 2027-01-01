package club.gusim.service;

import club.gusim.domain.Photo;
import club.gusim.repository.PhotoRepository;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.slf4j.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UploadService {
  private static final Logger log = LoggerFactory.getLogger(UploadService.class);
  private static final String PREFIX = "/uploads/";
  private final Path root;
  private final PhotoRepository photos;
  private final float quality;
  private final int maxEdge;

  public UploadService(
      @Value("${app.upload-dir}") String directory,
      @Value("${app.photo.jpeg-quality:0.75}") float quality,
      @Value("${app.photo.max-edge:0}") int maxEdge,
      PhotoRepository photos) {
    if (!(quality > 0 && quality <= 1))
      throw new IllegalStateException("PHOTO_JPEG_QUALITY는 0보다 크고 1 이하여야 합니다.");
    if (maxEdge < 0) throw new IllegalStateException("PHOTO_MAX_EDGE는 0 이상이어야 합니다.");
    this.root = Path.of(directory).toAbsolutePath();
    this.quality = quality;
    this.maxEdge = maxEdge;
    this.photos = photos;
  }

  public Path getRoot() {
    return root;
  }

  /** Location of a photo this server created; empty for any other address. */
  public Optional<Path> resolveFile(String url) {
    return url != null && url.matches("/uploads/[a-f0-9-]+\\.jpg")
        ? Optional.of(root.resolve(url.substring(PREFIX.length())))
        : Optional.empty();
  }

  public void validateUrl(String url) {
    if (url == null || url.isBlank()) return;
    if (resolveFile(url).filter(Files::isRegularFile).isEmpty())
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "먼저 사진 파일을 업로드해주세요.");
  }

  public String store(MultipartFile file, Long uploaderId) {
    if (file.isEmpty() || file.getSize() > 50 * 1024 * 1024)
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "50MB 이하 사진을 선택해주세요.");
    return write(file, uploaderId).url;
  }

  private Photo write(MultipartFile file, Long uploaderId) {
    if (file.isEmpty())
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "빈 파일은 첨부할 수 없습니다.");
    Path target = null;
    try {
      BufferedImage image = decode(file);
      Photo photo = new Photo();
      int orientation = ExifReader.read(file.getInputStream(), photo);
      image = JpegEncoder.prepare(image, orientation, maxEdge);
      Files.createDirectories(root);
      String key = UUID.randomUUID() + ".jpg";
      target = root.resolve(key);
      JpegEncoder.write(image, target, quality);
      photo.url = PREFIX + key;
      photo.uploaderId = uploaderId;
      photo.originalName = cleanFileName(file.getOriginalFilename());
      photo.originalSize = file.getSize();
      photo.storedSize = Files.size(target);
      photo.width = image.getWidth();
      photo.height = image.getHeight();
      return photos.save(photo);
    } catch (IOException exception) {
      discard(target, exception);
      log.warn("Upload could not be read or stored", exception);
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "이미지 파일을 읽거나 저장할 수 없습니다.");
    } catch (RuntimeException | Error exception) {
      discard(target, exception);
      throw exception;
    }
  }

  private BufferedImage decode(MultipartFile file) throws IOException {
    try (var stream = ImageIO.createImageInputStream(file.getInputStream())) {
      var readers = ImageIO.getImageReaders(stream);
      if (!readers.hasNext())
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "JPEG 또는 PNG 사진을 선택해주세요.");
      var reader = readers.next();
      try {
        reader.setInput(stream);
        String format = reader.getFormatName();
        if (!(format.equalsIgnoreCase("JPEG") || format.equalsIgnoreCase("PNG")))
          throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "JPEG 또는 PNG 사진을 선택해주세요.");
        return reader.read(0);
      } finally {
        reader.dispose();
      }
    }
  }

  private static String cleanFileName(String name) {
    // Some clients send a full path.
    if (name == null) return null;
    int directory = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
    return ExifReader.cleanText(name.substring(directory + 1), 255);
  }

  private static void discard(Path target, Throwable reason) {
    if (target == null) return;
    try {
      Files.deleteIfExists(target);
    } catch (IOException cleanup) {
      reason.addSuppressed(cleanup);
    }
  }

  /** Removes the file first: if that fails the row stays, so the removal can be retried. */
  public void remove(Photo photo) throws IOException {
    var file = resolveFile(photo.url);
    if (file.isPresent()) {
      Files.deleteIfExists(file.get());
      Files.deleteIfExists(getLegacySizeFile(file.get()));
    }
    photos.delete(photo.id);
  }

  public void validateAttachments(String category, List<String> images) {
    validateCount(category, images.size());
    if (new HashSet<>(images).size() != images.size())
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "같은 사진을 중복 첨부할 수 없습니다.");
    images.forEach(this::validateUrl);
    Map<String, Photo> rows = photos.findByUrls(images);
    long total = 0;
    for (String url : images) {
      total += originalSize(url, rows.get(url));
      if (total > 100L * 1024 * 1024)
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "첨부 사진의 합계는 100MB 이하여야 합니다.");
    }
  }

  private void validateCount(String category, int count) {
    if (!Set.of("PHOTO", "CRITIQUE", "BOARD").contains(category))
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "지원하지 않는 게시판입니다.");
    // Posts have no image-count cap; only the 100MB aggregate size limit applies.
    if (!category.equals("BOARD") && count < 1)
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "사진을 첨부해주세요.");
  }

  public long sizeForView(String url, Photo row) {
    try {
      return originalSize(url, row);
    } catch (ResponseStatusException exception) {
      return 0L;
    }
  }

  private long originalSize(String url, Photo row) {
    if (row != null && row.originalSize != null) return row.originalSize;
    try {
      Path image = resolveFile(url).orElseThrow(() -> new IOException("Not a stored photo"));
      // Historical files have no original-size metadata; use their stored bytes.
      Long legacy = readLegacyOriginalSize(image);
      return legacy != null ? legacy : Files.size(image);
    } catch (IOException exception) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "사진의 용량 정보를 읽을 수 없습니다. 다시 업로드해주세요.");
    }
  }

  private static Path getLegacySizeFile(Path image) {
    return image.resolveSibling(image.getFileName() + ".size");
  }

  /** Before the photos table existed, original sizes were kept in "name.jpg.size" files. */
  static Long readLegacyOriginalSize(Path image) throws IOException {
    Path metadata = getLegacySizeFile(image);
    if (!Files.exists(metadata)) return null;
    try {
      return Long.valueOf(Files.readString(metadata).strip());
    } catch (NumberFormatException exception) {
      throw new IOException("Invalid size file " + metadata, exception);
    }
  }

  public List<String> storeBatch(String category, List<MultipartFile> files, Long uploaderId) {
    validateCount(category, files.size());
    long total = 0;
    for (MultipartFile file : files) {
      if (file.isEmpty())
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "빈 파일은 첨부할 수 없습니다.");
      total += file.getSize();
      if (total > 100L * 1024 * 1024)
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "첨부 사진의 합계는 100MB 이하여야 합니다.");
    }
    List<Photo> stored = new ArrayList<>();
    try {
      for (MultipartFile file : files) stored.add(write(file, uploaderId));
      return stored.stream().map(photo -> photo.url).toList();
    } catch (RuntimeException | Error exception) {
      for (Photo photo : stored) {
        try {
          remove(photo);
        } catch (IOException | RuntimeException cleanup) {
          log.warn("Could not clean up {} after a failed batch", photo.url, cleanup);
        }
      }
      throw exception;
    }
  }
}
