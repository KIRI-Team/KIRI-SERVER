-- 회원당 알림 설정은 1행만 둔다. 혹시 중복이 있으면 가장 먼저 만든 행만 남긴다.
DELETE FROM member_setting a
USING member_setting b
WHERE a.member_id = b.member_id
  AND a.member_setting_id > b.member_setting_id;

CREATE UNIQUE INDEX uk_member_setting_member ON member_setting (member_id);
