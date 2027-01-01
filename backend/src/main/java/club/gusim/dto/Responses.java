package club.gusim.dto;

import club.gusim.domain.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class Responses {
  private Responses() {}

  public record MemberView(
      Long id, String name, String studentNumber, String role, boolean active, List<String> tags) {
    public static MemberView from(Member m, List<String> tags) {
      return new MemberView(m.id, m.name, m.studentNumber, m.role, m.active, tags);
    }
  }

  public record EquipmentView(
      Long id, String type, String maker, String model, String description) {
    public static EquipmentView from(Equipment e) {
      return new EquipmentView(e.id, e.type, e.maker, e.model, e.description);
    }
  }

  public record Profile(
      Long id,
      String name,
      String studentNumber,
      String role,
      String bio,
      String avatar,
      List<EquipmentView> equipment,
      List<String> tags) {
    public static Profile from(Member m, List<Equipment> gear, List<String> tags) {
      return new Profile(
          m.id,
          m.name,
          m.studentNumber,
          m.role,
          m.bio,
          m.avatar,
          gear.stream().map(EquipmentView::from).toList(),
          tags);
    }
  }

  public record PostView(
      Long id,
      Long authorId,
      String author,
      String title,
      String content,
      String category,
      String image,
      Instant date,
      List<String> authorTags,
      List<String> images,
      String boardCategory,
      List<Long> imageSizes,
      String authorAvatar,
      List<PostPhoto> photos) {
    public static PostView from(
        Post p,
        List<String> authorTags,
        List<Long> imageSizes,
        String authorName,
        String authorAvatar,
        List<PostPhoto> photos) {
      return new PostView(
          p.id,
          p.authorId,
          authorName,
          p.title,
          p.content,
          p.category,
          p.image,
          p.date,
          authorTags,
          p.images == null || p.images.isEmpty()
              ? (p.image == null || p.image.isBlank() ? List.of() : List.of(p.image))
              : List.copyOf(p.images),
          p.category.equals("BOARD") ? (p.boardCategory == null ? "CHAT" : p.boardCategory) : null,
          imageSizes,
          authorAvatar,
          photos);
    }
  }

  public record Exif(
      String takenAt,
      String cameraMake,
      String cameraModel,
      String lensModel,
      Double focalLength,
      Double aperture,
      String exposureTime,
      Integer iso) {
    private static final Exif EMPTY = new Exif(null, null, null, null, null, null, null, null);

    /** Null when the photo carries no EXIF at all. */
    public static Exif from(Photo p) {
      Exif exif =
          new Exif(
              p.takenAt,
              p.cameraMake,
              p.cameraModel,
              p.lensModel,
              p.focalLength,
              p.aperture,
              p.exposureTime,
              p.iso);
      return exif.equals(EMPTY) ? null : exif;
    }
  }

  public record PostPhoto(String url, Integer width, Integer height, Exif exif) {
    public static PostPhoto from(String url, Photo row) {
      return row == null
          ? new PostPhoto(url, null, null, null)
          : new PostPhoto(url, row.width, row.height, Exif.from(row));
    }
  }

  public record PhotoUse(String type, Long postId, String title) {}

  public record AdminPhoto(
      Long id,
      String url,
      Long uploaderId,
      String uploaderName,
      String originalName,
      Long originalSize,
      Long storedSize,
      Integer width,
      Integer height,
      Instant createdAt,
      Exif exif,
      List<PhotoUse> usages) {
    public static AdminPhoto from(Photo p, String uploaderName, List<PhotoUsage> usages) {
      return new AdminPhoto(
          p.id,
          p.url,
          p.uploaderId,
          uploaderName,
          p.originalName,
          p.originalSize,
          p.storedSize,
          p.width,
          p.height,
          p.createdAt,
          Exif.from(p),
          usages.stream().map(u -> new PhotoUse(u.type(), u.postId(), u.title())).toList());
    }
  }

  public record PhotoPage(
      List<AdminPhoto> items, int page, int size, long totalItems, int totalPages) {}

  public record UploaderUsage(Long memberId, String name, long count, long bytes) {}

  /** Disk values are null when the file system cannot report them. */
  public record PhotoSummary(
      long totalCount,
      long totalStoredBytes,
      long totalOriginalBytes,
      long unusedCount,
      long unusedBytes,
      Long diskTotalBytes,
      Long diskFreeBytes,
      List<UploaderUsage> byUploader) {}

  public record PhotoCleanup(long deletedCount, long freedBytes) {}

  public record DirectoryEntry(Long id, String name, String avatar, String bio, String position) {}

  public record MemberDirectory(List<DirectoryEntry> officers, List<DirectoryEntry> members) {}

  public record MemberProfile(
      Long id,
      String name,
      String avatar,
      String bio,
      List<String> tags,
      List<EquipmentView> equipment,
      List<PostView> photos) {}

  public record OfficerView(
      Long id,
      Long memberId,
      String name,
      String position,
      String bio,
      String photo,
      int sortOrder) {
    public static OfficerView from(Officer o) {
      return new OfficerView(o.id, o.memberId, o.name, o.position, o.bio, o.photo, o.sortOrder);
    }
  }

  public record PageView(String slug, String title, String content) {
    public static PageView from(SitePage p) {
      return new PageView(p.slug, p.title, p.content);
    }
  }

  public record ActivityView(
      Long id, int generation, LocalDate date, String place, double latitude, double longitude) {
    public static ActivityView from(Activity a) {
      return new ActivityView(a.id, a.generation, a.date, a.place, a.latitude, a.longitude);
    }
  }

  public record Error(String code, String message) {}

  public record Upload(String url) {}

  public record UploadBatch(List<String> urls) {}

  public record Csrf(String token, String headerName) {}
}
