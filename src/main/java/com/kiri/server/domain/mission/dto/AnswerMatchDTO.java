package com.kiri.server.domain.mission.dto;

import com.kiri.server.domain.mission.enums.Category;

// 가족 답변과 주간 미션 후보를 이어 볼 때 주고받는 값
public class AnswerMatchDTO {

    // 주간 미션 후보 (기존 추천 점수 순)
    public record MissionCandidate(
            Long missionId,
            String title,
            Category category,
            String summary
    ) {}

    // 추천 근거 후보 답변 (familyQuestionId가 같으면 같은 질문에 단 답변)
    public record AnswerCandidate(
            Long answerId,
            Long familyQuestionId,
            String question,
            String answer
    ) {}

    // 서로 이어지는 미션과 답변
    public record Match(
            Long missionId,
            Long answerId
    ) {}
}
