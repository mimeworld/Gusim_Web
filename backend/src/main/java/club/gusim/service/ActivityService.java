package club.gusim.service;

import club.gusim.domain.Activity;
import club.gusim.dto.Requests;
import club.gusim.dto.Responses;
import club.gusim.repository.ActivityRepository;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ActivityService {
    private final ActivityRepository activities;

    public ActivityService(ActivityRepository activities) {
        this.activities = activities;
    }

    public List<Responses.ActivityView> list() {
        return activities.findAll().stream().map(Responses.ActivityView::from).toList();
    }

    public Responses.ActivityView create(Requests.Activity input) {
        return Responses.ActivityView.from(activities.create(toActivity(null, input)));
    }

    public Responses.ActivityView update(Long id, Requests.Activity input) {
        return activities
                .update(toActivity(id, input))
                .map(Responses.ActivityView::from)
                .orElseThrow(ActivityService::createNotFound);
    }

    public void delete(Long id) {
        if (!activities.delete(id)) throw createNotFound();
    }

    private static Activity toActivity(Long id, Requests.Activity input) {
        Activity activity = new Activity();
        activity.id = id;
        activity.generation = input.generation();
        activity.date = input.date();
        activity.place = input.place().strip();
        activity.latitude = input.latitude();
        activity.longitude = input.longitude();
        return activity;
    }

    private static ResponseStatusException createNotFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "활동 기록을 찾을 수 없습니다.");
    }
}
