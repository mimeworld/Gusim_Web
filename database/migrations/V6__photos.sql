-- V5까지 적용한 기존 MySQL DB에 한 번만 적용하세요. 신규 DB에는 schema.sql만 적용.
-- 새 백엔드를 시작하기 전에 적용하고, 적용 전 DB와 업로드 볼륨을 함께 백업하세요.
-- 업로드 사진 정보와 EXIF. 원본 파일과 GPS 위치는 저장하지 않습니다.
-- taken_at은 시간대 없는 카메라 현지 시각(예: 2026-12-25T14:03:22)입니다.
CREATE TABLE photos (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 url VARCHAR(100) NOT NULL UNIQUE, uploader_id BIGINT NULL,
 original_name VARCHAR(255), original_size BIGINT, stored_size BIGINT,
 width INT, height INT, created_at TIMESTAMP(6) NOT NULL,
 taken_at VARCHAR(19), camera_make VARCHAR(100), camera_model VARCHAR(100), lens_model VARCHAR(150),
 focal_length DOUBLE, aperture DOUBLE, exposure_time VARCHAR(20), iso INT,
 CONSTRAINT fk_photo_uploader FOREIGN KEY (uploader_id) REFERENCES users(id),
 INDEX ix_photos_created (created_at), INDEX ix_photos_stored_size (stored_size)
);
-- 비로그인 사진 요청마다 공개 여부를 조회하므로 주소 인덱스를 추가합니다.
ALTER TABLE post_images ADD INDEX ix_post_images_url (image_url(100));
-- 기존 사진 등록. 크기 값은 NULL로 두며 백엔드가 시작할 때 실제 파일에서 채웁니다.
-- 과거 사진의 EXIF는 업로드 때 이미 제거되어 복구할 수 없습니다.
INSERT INTO photos(url,uploader_id,created_at)
 SELECT pi.image_url, MIN(p.author_id), MIN(p.date)
 FROM post_images pi JOIN posts p ON p.id=pi.post_id
 WHERE pi.image_url REGEXP '^/uploads/[a-f0-9-]+[.]jpg$'
 GROUP BY pi.image_url;
-- 프로필·임원 사진은 실제 업로드 시각을 알 수 없어 적용 시각을 기록합니다.
INSERT INTO photos(url,uploader_id,created_at)
 SELECT u.avatar, MIN(u.id), CURRENT_TIMESTAMP(6)
 FROM users u
 WHERE u.avatar REGEXP '^/uploads/[a-f0-9-]+[.]jpg$'
   AND NOT EXISTS (SELECT 1 FROM photos x WHERE x.url=u.avatar)
 GROUP BY u.avatar;
-- 임원 사진은 어느 관리자가 올렸는지 기록이 없어 올린 회원을 비워 둡니다.
INSERT INTO photos(url,uploader_id,created_at)
 SELECT DISTINCT o.photo, NULL, CURRENT_TIMESTAMP(6)
 FROM officers o
 WHERE o.photo REGEXP '^/uploads/[a-f0-9-]+[.]jpg$'
   AND NOT EXISTS (SELECT 1 FROM photos x WHERE x.url=o.photo);
