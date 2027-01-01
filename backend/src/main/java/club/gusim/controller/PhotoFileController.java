package club.gusim.controller;

import club.gusim.auth.service.LoginService;
import club.gusim.service.PhotoService;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.nio.file.*;
import org.springframework.core.io.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Serves stored JPGs only; every other name under /uploads (such as .size files) is a 404. */
@RestController
public class PhotoFileController {
    private final LoginService login;
    private final PhotoService photos;

    public PhotoFileController(LoginService login, PhotoService photos) {
        this.login = login;
        this.photos = photos;
    }

    @GetMapping("/uploads/{name:[a-f0-9-]+\\.jpg}")
    public ResponseEntity<Resource> getFile(@PathVariable String name, HttpServletRequest request)
            throws IOException {
        // getSession(false): viewing a public photo must not create a session.
        Path file = photos.findFile("/uploads/" + name, isLoggedIn(request.getSession(false)));
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                // Access depends on the login, so browsers revalidate and shared caches keep nothing.
                .cacheControl(CacheControl.noCache().cachePrivate())
                .lastModified(Files.getLastModifiedTime(file).toMillis())
                .body(new FileSystemResource(file));
    }

    private boolean isLoggedIn(HttpSession session) {
        try {
            login.current(session);
            return true;
        } catch (ResponseStatusException | IllegalStateException exception) {
            return false; // IllegalStateException: a parallel request already ended the session.
        }
    }
}
