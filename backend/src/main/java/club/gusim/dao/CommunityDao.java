package club.gusim.dao;

import club.gusim.domain.*;
import java.util.*;

public interface CommunityDao {
  Optional<Member> member(Long id);

  Optional<Member> byStudentNumber(String number);

  List<Member> members();

  Member saveMember(Member member);

  Member updateProfile(Long id, String name, String bio, String avatar);

  List<Post> posts(String category, String boardCategory);

  List<Post> photosByAuthor(Long authorId);

  Post savePost(Post post);

  Optional<Post> updatePost(Post post, Long authorId);

  Optional<Post> post(Long id);

  boolean deletePost(Long id, Long authorId);

  List<Equipment> equipment(Long userId);

  Equipment saveEquipment(Equipment equipment);

  void deleteEquipment(Long id, Long userId);

  List<Officer> officers();

  Optional<Officer> officer(Long id);

  Optional<Officer> officerForMember(Long memberId);

  Officer saveOfficer(Officer officer);

  void deleteOfficer(Long id);

  Optional<SitePage> page(String slug);

  SitePage savePage(SitePage page);

  List<Photo> findPhotos();

  Optional<Photo> findPhoto(Long id);

  List<Photo> findPhotosByUrls(Collection<String> urls);

  Photo savePhoto(Photo photo);

  void deletePhoto(Long id);

  /** Every photo referenced by a post; the usage type is the post category. */
  List<PhotoUsage> findPostPhotoUsages();

  /** True when a PHOTO post, a profile or an officer card shows the photo to visitors. */
  boolean isPublicPhoto(String url);

  /** Newest date first; the latest entry first within one day. */
  List<Activity> findActivities();

  Activity createActivity(Activity activity);

  Optional<Activity> updateActivity(Activity changes);

  boolean deleteActivity(Long id);
}
