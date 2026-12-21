package com.kiri.server.domain.mission.service;

import com.kiri.server.domain.mission.dto.AnswerMatchDTO;

import java.util.List;
import java.util.Optional;

/**
 * 주간 미션 후보와 가족 답변 중 서로 이어지는 미션과 답변을 하나 고른다.
 * 판단 방식(지금은 AI)을 바꿀 때 이 구현만 갈아 끼운다.
 */
public interface AnswerMissionMatcher {

    // 이어지는 미션과 답변이 없으면 빈 값. 판단 자체가 실패하면 예외를 던진다
    Optional<AnswerMatchDTO.Match> match(List<AnswerMatchDTO.MissionCandidate> missions, List<AnswerMatchDTO.AnswerCandidate> answers);
}
