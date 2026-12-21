package com.kiri.server.domain.mission.service;

import com.kiri.server.domain.mission.dto.AnswerMatchDTO;
import com.kiri.server.domain.mission.enums.Category;
import com.kiri.server.global.ai.service.AiService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiAnswerMissionMatcherTest {

    private static final List<AnswerMatchDTO.MissionCandidate> MISSIONS = List.of(
            new AnswerMatchDTO.MissionCandidate(55L, "여의도 한강공원 산책하기", Category.OUTDOOR, "한강을 따라 걷는 공원이다."));

    private static final List<AnswerMatchDTO.AnswerCandidate> ANSWERS = List.of(
            new AnswerMatchDTO.AnswerCandidate(345L, 10L, "요즘 가장 가 보고 싶은 곳은?", "한강"));

    @InjectMocks
    private AiAnswerMissionMatcher matcher;

    @Mock
    private AiService aiService;

    @Test
    @DisplayName("AI가 고른 미션과 답변을 돌려준다.")
    void match() {
        when(aiService.matchAnswerToMission(MISSIONS, ANSWERS)).thenReturn(new AnswerMatchDTO.Match(55L, 345L));

        assertThat(matcher.match(MISSIONS, ANSWERS)).contains(new AnswerMatchDTO.Match(55L, 345L));
    }

    @Test
    @DisplayName("AI가 이어지는 쌍이 없다고 하면 빈 값을 돌려준다.")
    void match_none() {
        when(aiService.matchAnswerToMission(MISSIONS, ANSWERS)).thenReturn(null);

        assertThat(matcher.match(MISSIONS, ANSWERS)).isEmpty();
    }

    @Test
    @DisplayName("후보 미션이나 답변이 없으면 AI를 부르지 않는다.")
    void match_emptyInput() {
        assertThat(matcher.match(List.of(), ANSWERS)).isEmpty();
        assertThat(matcher.match(MISSIONS, List.of())).isEmpty();

        verifyNoInteractions(aiService);
    }
}
