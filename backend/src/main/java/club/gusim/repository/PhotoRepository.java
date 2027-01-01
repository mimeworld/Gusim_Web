package club.gusim.repository;

import club.gusim.dao.CommunityDao;
import club.gusim.domain.*;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
public class PhotoRepository {
    private final CommunityDao dao;

    public PhotoRepository(CommunityDao dao) {
        this.dao = dao;
    }

    public List<Photo> findAll() {
        return dao.findPhotos();
    }

    public Optional<Photo> find(Long id) {
        return dao.findPhoto(id);
    }

    public Map<String, Photo> findByUrls(Collection<String> urls) {
        Map<String, Photo> found = new HashMap<>();
        if (!urls.isEmpty()) for (Photo photo : dao.findPhotosByUrls(urls)) found.put(photo.url, photo);
        return found;
    }

    public Photo save(Photo photo) {
        return dao.savePhoto(photo);
    }

    public void delete(Long id) {
        dao.deletePhoto(id);
    }

    public List<PhotoUsage> findPostUsages() {
        return dao.findPostPhotoUsages();
    }

    public boolean isPublic(String url) {
        return dao.isPublicPhoto(url);
    }
}
