package com.kiri.server.domain.mission.service;

import com.kiri.server.domain.mission.dto.AnswerMatchDTO;
import com.kiri.server.global.ai.service.AiService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

// 후보 미션과 답변을 한 번에 AI에 넘겨 가족당 주 1회 판단한다
@Component
@RequiredArgsConstructor
public class AiAnswerMissionMatcher implements AnswerMissionMatcher {

    private final AiService aiService;

    @Override
    public Optional<AnswerMatchDTO.Match> match(List<AnswerMatchDTO.MissionCandidate> missions, List<AnswerMatchDTO.AnswerCandidate> answers) {
        if (missions.isEmpty() || answers.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(aiService.matchAnswerToMission(missions, answers));
    }
}
