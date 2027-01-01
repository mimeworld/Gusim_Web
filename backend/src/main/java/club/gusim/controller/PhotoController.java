package club.gusim.controller;

import club.gusim.auth.service.LoginService;
import club.gusim.dto.Responses;
import club.gusim.service.PhotoService;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/photos")
public class PhotoController {
    private final LoginService login;
    private final PhotoService photos;

    public PhotoController(LoginService login, PhotoService photos) {
        this.login = login;
        this.photos = photos;
    }

    @GetMapping
    public Responses.PhotoPage list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "40") int size,
            @RequestParam(required = false) Long uploaderId,
            @RequestParam(defaultValue = "ALL") String usage,
            @RequestParam(defaultValue = "NEWEST") String sort,
            @RequestParam(required = false) String q,
            HttpSession session) {
        login.requireAdmin(session);
        return photos.list(page, size, uploaderId, usage, sort, q);
    }

    @GetMapping("/summary")
    public Responses.PhotoSummary summarize(HttpSession session) {
        login.requireAdmin(session);
        return photos.summarize();
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<Resource> download(@PathVariable Long id, HttpSession session) {
        login.requireAdmin(session);
        var download = photos.download(id);
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(download.name(), StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .body(new FileSystemResource(download.file()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id, HttpSession session) {
        login.requireAdmin(session);
        photos.delete(id);
    }

    @PostMapping("/cleanup")
    public Responses.PhotoCleanup cleanUp(HttpSession session) {
        login.requireAdmin(session);
        return photos.cleanUp();
    }
}
