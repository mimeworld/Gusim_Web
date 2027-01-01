package club.gusim.controller;

import club.gusim.auth.service.LoginService;
import club.gusim.dto.Requests;
import club.gusim.dto.Responses;
import club.gusim.service.ActivityService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ActivityController {
    private final LoginService login;
    private final ActivityService activities;

    public ActivityController(LoginService login, ActivityService activities) {
        this.login = login;
        this.activities = activities;
    }

    @GetMapping("/activities")
    public List<Responses.ActivityView> list() {
        return activities.list();
    }

    @PostMapping("/admin/activities")
    @ResponseStatus(HttpStatus.CREATED)
    public Responses.ActivityView create(
            @Valid @RequestBody Requests.Activity input, HttpSession session) {
        login.requireAdmin(session);
        return activities.create(input);
    }

    @PutMapping("/admin/activities/{id}")
    public Responses.ActivityView update(
            @PathVariable Long id, @Valid @RequestBody Requests.Activity input, HttpSession session) {
        login.requireAdmin(session);
        return activities.update(id, input);
    }

    @DeleteMapping("/admin/activities/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id, HttpSession session) {
        login.requireAdmin(session);
        activities.delete(id);
    }
}
