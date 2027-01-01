package club.gusim.repository;

import club.gusim.dao.CommunityDao;
import club.gusim.domain.Activity;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class ActivityRepository {
    private final CommunityDao dao;

    public ActivityRepository(CommunityDao dao) {
        this.dao = dao;
    }

    public List<Activity> findAll() {
        return dao.findActivities();
    }

    public Activity create(Activity activity) {
        return dao.createActivity(activity);
    }

    public Optional<Activity> update(Activity changes) {
        return dao.updateActivity(changes);
    }

    public boolean delete(Long id) {
        return dao.deleteActivity(id);
    }
}
