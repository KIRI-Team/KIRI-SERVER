-- 관광공사 이미지 주소 중 http로 저장된 것을 https로 변경 (같은 경로를 https로도 제공)
UPDATE mission
SET image_url = replace(image_url, 'http://tong.visitkorea.or.kr/', 'https://tong.visitkorea.or.kr/')
WHERE image_url LIKE 'http://tong.visitkorea.or.kr/%';

UPDATE place
SET image_url = replace(image_url, 'http://tong.visitkorea.or.kr/', 'https://tong.visitkorea.or.kr/')
WHERE image_url LIKE 'http://tong.visitkorea.or.kr/%';

UPDATE kiri_pick
SET image_url = replace(image_url, 'http://tong.visitkorea.or.kr/', 'https://tong.visitkorea.or.kr/')
WHERE image_url LIKE 'http://tong.visitkorea.or.kr/%';
