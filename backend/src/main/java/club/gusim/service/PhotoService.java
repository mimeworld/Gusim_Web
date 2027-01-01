package club.gusim.service;

import static org.springframework.http.HttpStatus.*;

import club.gusim.domain.*;
import club.gusim.dto.Responses;
import club.gusim.repository.*;
import java.io.IOException;
import java.nio.file.*;
import java.text.Normalizer;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;
import org.slf4j.*;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Photo administration. Filtering happens in memory: a club archive holds thousands of rows. */
@Service
public class PhotoService {
    private static final Logger log = LoggerFactory.getLogger(PhotoService.class);
    private static final Duration DRAFT_PROTECTION = Duration.ofHours(24);
    private static final Set<String> USAGES =
            Set.of("ALL", "PHOTO", "CRITIQUE", "BOARD", "AVATAR", "OFFICER", "UNUSED");
    private final PhotoRepository photos;
    private final MemberRepository members;
    private final ContentRepository content;
    private final UploadService uploads;
    private final PhotoUsageLock lock;

    public PhotoService(
            PhotoRepository photos,
            MemberRepository members,
            ContentRepository content,
            UploadService uploads,
            PhotoUsageLock lock) {
        this.photos = photos;
        this.members = members;
        this.content = content;
        this.uploads = uploads;
        this.lock = lock;
    }

    private Map<Long, String> mapMemberNames(List<Member> all) {
        return all.stream().collect(Collectors.toMap(m -> m.id, m -> m.name));
    }

    private Map<String, List<PhotoUsage>> findUsages(List<Member> all) {
        Map<Long, String> names = mapMemberNames(all);
        List<PhotoUsage> found = new ArrayList<>(photos.findPostUsages());
        for (Member member : all) found.add(new PhotoUsage(member.avatar, "AVATAR", null, member.name));
        for (Officer officer : content.officers()) {
            String name = officer.memberId == null ? null : names.get(officer.memberId);
            found.add(
                    new PhotoUsage(officer.photo, "OFFICER", null, name == null ? officer.name : name));
        }
        return found.stream()
                .filter(usage -> usage.url() != null && !usage.url().isBlank())
                .collect(Collectors.groupingBy(PhotoUsage::url));
    }

    public Responses.PhotoPage list(
            int page, int size, Long uploaderId, String usage, String sort, String q) {
        if (page < 0 || size < 1 || size > 100)
            throw new ResponseStatusException(BAD_REQUEST, "페이지는 0 이상, 크기는 1~100이어야 합니다.");
        if (!USAGES.contains(usage) || !Set.of("NEWEST", "LARGEST").contains(sort))
            throw new ResponseStatusException(BAD_REQUEST, "지원하지 않는 사용처 또는 정렬입니다.");
        List<Member> all = members.findAll();
        Map<Long, String> names = mapMemberNames(all);
        Map<String, List<PhotoUsage>> used = findUsages(all);
        String search = q == null ? "" : normalizeForSearch(q.strip());
        Comparator<Photo> order =
                Comparator.comparing((Photo p) -> p.createdAt)
                        .thenComparing(p -> p.id)
                        .reversed();
        if (sort.equals("LARGEST"))
            order =
                    Comparator.comparingLong((Photo p) -> p.storedSize == null ? -1 : p.storedSize)
                            .reversed()
                            .thenComparing(order);
        List<Photo> matches =
                photos.findAll().stream()
                        .filter(p -> uploaderId == null || uploaderId.equals(p.uploaderId))
                        .filter(p -> matchesUsage(used.getOrDefault(p.url, List.of()), usage))
                        .filter(
                                p ->
                                        search.isEmpty()
                                                || normalizeForSearch(p.originalName).contains(search)
                                                || normalizeForSearch(findUploaderName(names, p)).contains(search))
                        .sorted(order)
                        .toList();
        return new Responses.PhotoPage(
                matches.stream()
                        .skip((long) page * size)
                        .limit(size)
                        .map(
                                p ->
                                        Responses.AdminPhoto.from(
                                                p, findUploaderName(names, p), used.getOrDefault(p.url, List.of())))
                        .toList(),
                page,
                size,
                matches.size(),
                (matches.size() + size - 1) / size);
    }

    private static String findUploaderName(Map<Long, String> names, Photo photo) {
        return photo.uploaderId == null ? null : names.get(photo.uploaderId);
    }

    private static boolean matchesUsage(List<PhotoUsage> usages, String wanted) {
        return switch (wanted) {
            case "ALL" -> true;
            case "UNUSED" -> usages.isEmpty();
            default -> usages.stream().anyMatch(usage -> usage.type().equals(wanted));
        };
    }

    private static String normalizeForSearch(String value) {
        return value == null
                ? ""
                : Normalizer.normalize(value, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }

    private static long getStoredBytes(Photo photo) {
        return photo.storedSize == null ? 0 : photo.storedSize;
    }

    public Responses.PhotoSummary summarize() {
        List<Member> all = members.findAll();
        Map<Long, String> names = mapMemberNames(all);
        Set<String> used = findUsages(all).keySet();
        List<Photo> rows = photos.findAll();
        List<Photo> unused = rows.stream().filter(p -> !used.contains(p.url)).toList();
        // HashMap keeps the null key that groups photos without a known uploader.
        Map<Long, long[]> totals = new HashMap<>();
        for (Photo photo : rows) {
            long[] total = totals.computeIfAbsent(photo.uploaderId, id -> new long[2]);
            total[0]++;
            total[1] += getStoredBytes(photo);
        }
        Long diskTotal = null, diskFree = null;
        try {
            Files.createDirectories(uploads.getRoot());
            FileStore disk = Files.getFileStore(uploads.getRoot());
            diskTotal = disk.getTotalSpace();
            diskFree = disk.getUsableSpace();
        } catch (IOException exception) {
            log.warn("Could not read disk capacity", exception);
        }
        return new Responses.PhotoSummary(
                rows.size(),
                rows.stream().mapToLong(PhotoService::getStoredBytes).sum(),
                rows.stream().mapToLong(p -> p.originalSize == null ? 0 : p.originalSize).sum(),
                unused.size(),
                unused.stream().mapToLong(PhotoService::getStoredBytes).sum(),
                diskTotal,
                diskFree,
                totals.entrySet().stream()
                        .map(
                                e ->
                                        new Responses.UploaderUsage(
                                                e.getKey(),
                                                e.getKey() == null ? null : names.get(e.getKey()),
                                                e.getValue()[0],
                                                e.getValue()[1]))
                        .sorted(Comparator.comparingLong(Responses.UploaderUsage::bytes).reversed())
                        .toList());
    }

    private Photo find(Long id) {
        return photos
                .find(id)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "사진을 찾을 수 없습니다."));
    }

    public record Download(Path file, String name) {}

    public Download download(Long id) {
        Photo photo = find(id);
        Path file =
                uploads
                        .resolveFile(photo.url)
                        .filter(Files::isRegularFile)
                        .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "사진 파일을 찾을 수 없습니다."));
        String uploader =
                photo.uploaderId == null
                        ? "알수없음"
                        : members.find(photo.uploaderId).map(m -> m.name).orElse("알수없음");
        String original =
                photo.originalName == null ? "" : photo.originalName.replaceFirst("\\.[^.]*$", "");
        String name =
                sanitize(uploader, "알수없음")
                        + "_"
                        + LocalDate.ofInstant(photo.createdAt, ZoneId.of("Asia/Seoul"))
                        + "_"
                        + sanitize(original, "사진")
                        + ".jpg";
        return new Download(file, name);
    }

    private static String sanitize(String part, String fallback) {
        String clean = ExifReader.cleanText(part.replaceAll("[\\\\/:*?\"<>|]", ""), 100);
        return clean == null ? fallback : clean;
    }

    public void delete(Long id) {
        lock.runWhileRemoving(
                () -> {
                    Photo photo = find(id);
                    if (findUsages(members.findAll()).containsKey(photo.url))
                        throw new ResponseStatusException(CONFLICT, "사용 중인 사진은 삭제할 수 없습니다.");
                    try {
                        uploads.remove(photo);
                    } catch (IOException exception) {
                        log.warn("Could not delete {}", photo.url, exception);
                        throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "사진 파일을 삭제하지 못했습니다.");
                    }
                    return null;
                });
    }

    public Responses.PhotoCleanup cleanUp() {
        return lock.runWhileRemoving(
                () -> {
                    Instant limit = Instant.now().minus(DRAFT_PROTECTION);
                    Set<String> used = findUsages(members.findAll()).keySet();
                    long count = 0, freed = 0;
                    for (Photo photo : photos.findAll()) {
                        if (used.contains(photo.url) || !photo.createdAt.isBefore(limit)) continue;
                        try {
                            uploads.remove(photo);
                            count++;
                            freed += getStoredBytes(photo);
                        } catch (IOException | RuntimeException exception) {
                            log.warn("Could not delete {}", photo.url, exception);
                        }
                    }
                    return new Responses.PhotoCleanup(count, freed);
                });
    }

    /** The file behind a public address, or an error the visitor may see. */
    public Path findFile(String url, boolean isLoggedIn) {
        // Checked before existence so visitors cannot probe which private files exist.
        if (!isLoggedIn && !photos.isPublic(url))
            throw new ResponseStatusException(UNAUTHORIZED, "로그인이 필요합니다.");
        return uploads
                .resolveFile(url)
                .filter(Files::isRegularFile)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "사진을 찾을 수 없습니다."));
    }
}
