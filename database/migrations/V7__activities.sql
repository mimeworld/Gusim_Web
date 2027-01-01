-- V6까지 적용한 기존 MySQL DB에 한 번만 적용하세요. 신규 DB에는 schema.sql만 적용.
-- 새 백엔드를 시작하기 전에 적용하세요. 테이블만 추가하며 기존 데이터는 바꾸지 않습니다.
-- 기수별 활동 기록. 좌표는 지도 표시용 WGS84 위도·경도입니다.
CREATE TABLE activities (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 generation INT NOT NULL, activity_date DATE NOT NULL, place VARCHAR(100) NOT NULL,
 latitude DOUBLE NOT NULL, longitude DOUBLE NOT NULL
);
