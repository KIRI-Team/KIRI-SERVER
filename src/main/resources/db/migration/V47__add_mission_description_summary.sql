-- 미션 상세·초대장에 보여줄 설명 요약. 원문(description)은 그대로 두고, 90자로 자르면 문장 중간에서 끊기는 미션만 AI 요약을 저장한다.
ALTER TABLE mission
    ADD COLUMN description_summary VARCHAR(255),
    ADD COLUMN summary_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    ADD COLUMN summary_attempts INTEGER NOT NULL DEFAULT 0;

CREATE INDEX idx_mission_summary_status ON mission (summary_status, status);
