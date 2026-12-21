ALTER TABLE family_mission_recommendation
    ADD COLUMN basis_member_answer_id BIGINT;

ALTER TABLE family_mission_recommendation
    ADD CONSTRAINT fk_family_mission_recommendation_basis_member_answer
        FOREIGN KEY (basis_member_answer_id) REFERENCES member_answer (member_answer_id) ON DELETE SET NULL;
