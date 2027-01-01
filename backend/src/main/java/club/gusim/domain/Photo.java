package club.gusim.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** One stored JPG. EXIF columns are nullable; GPS data is intentionally never kept. */
@Entity
@Table(name = "photos")
public class Photo {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, unique = true, length = 100)
    public String url;

    // Unknown for files that predate this table.
    public Long uploaderId;

    @Column(length = 255)
    public String originalName;

    public Long originalSize;
    public Long storedSize;
    public Integer width;
    public Integer height;

    @Column(nullable = false, updatable = false)
    public Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);

    // Camera-local time without a zone, e.g. 2026-12-25T14:03:22.
    @Column(length = 19)
    public String takenAt;

    @Column(length = 100)
    public String cameraMake;

    @Column(length = 100)
    public String cameraModel;

    @Column(length = 150)
    public String lensModel;

    public Double focalLength;
    public Double aperture;

    @Column(length = 20)
    public String exposureTime;

    public Integer iso;

    public Photo() {}
}
