package com.kiri.server.domain.mission.scheduler;

import com.kiri.server.domain.family.repository.FamilyRepository;
import com.kiri.server.domain.mission.dto.MissionResDTO;
import com.kiri.server.domain.mission.service.FamilyMissionRecommendationService;
import com.kiri.server.domain.mission.service.WeeklyMissionSelector;
import com.kiri.server.domain.mission.service.WeeklyMissionSelector.MatchOutcome;
import com.kiri.server.domain.mission.service.WeeklyMissionSelector.Selection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WeeklyMissionRecommendationSchedulerTest {

    @InjectMocks
    private WeeklyMissionRecommendationScheduler scheduler;

    @Mock
    private FamilyRepository familyRepository;

    @Mock
    private WeeklyMissionSelector weeklyMissionSelector;

    @Mock
    private FamilyMissionRecommendationService familyMissionRecommendationService;

    private final MissionResDTO.Recommendation recommendation = MissionResDTO.Recommendation.builder()
            .missionId(10L)
            .score(new BigDecimal("0.9"))
            .build();

    @Test
    @DisplayName("모든 가족의 이번 주 미션을 고른 미션과 근거 답변으로 저장한다.")
    void refreshWeeklyRecommendationsRefreshesAllFamilies() {
        when(familyRepository.findActiveIds()).thenReturn(List.of(1L, 2L, 3L));
        when(weeklyMissionSelector.select(anyLong(), eq(true))).thenReturn(new Selection(recommendation, 30L, MatchOutcome.MATCHED));

        scheduler.refreshWeeklyRecommendations();

        for (Long familyId : List.of(1L, 2L, 3L)) {
            verify(weeklyMissionSelector).select(familyId, true);
            verify(familyMissionRecommendationService).saveWeeklyMission(familyId, recommendation, 30L);
        }
    }

    @Test
    @DisplayName("한 가족의 미션 선정에 실패해도 나머지 가족의 미션을 저장한다.")
    void refreshWeeklyRecommendationsContinuesWhenSelectionFails() {
        when(familyRepository.findActiveIds()).thenReturn(List.of(1L, 2L));
        when(weeklyMissionSelector.select(1L, true)).thenThrow(new RuntimeException("추천 계산 실패"));
        when(weeklyMissionSelector.select(2L, true)).thenReturn(new Selection(recommendation, null, MatchOutcome.NO_MATCH));

        assertDoesNotThrow(() -> scheduler.refreshWeeklyRecommendations());

        verify(familyMissionRecommendationService, never()).saveWeeklyMission(eq(1L), any(), any());
        verify(familyMissionRecommendationService).saveWeeklyMission(2L, recommendation, null);
    }

    @Test
    @DisplayName("한 가족의 미션 저장에 실패해도 나머지 가족의 미션을 저장한다.")
    void refreshWeeklyRecommendationsContinuesWhenSavingFails() {
        when(familyRepository.findActiveIds()).thenReturn(List.of(1L, 2L));
        when(weeklyMissionSelector.select(anyLong(), eq(true))).thenReturn(new Selection(recommendation, null, MatchOutcome.NO_MATCH));
        doThrow(new RuntimeException("추천 저장 실패")).when(familyMissionRecommendationService).saveWeeklyMission(1L, recommendation, null);

        assertDoesNotThrow(() -> scheduler.refreshWeeklyRecommendations());

        verify(familyMissionRecommendationService).saveWeeklyMission(1L, recommendation, null);
        verify(familyMissionRecommendationService).saveWeeklyMission(2L, recommendation, null);
    }

    @Test
    @DisplayName("고를 미션이 없는 가족은 저장하지 않는다.")
    void refreshWeeklyRecommendationsSkipsFamilyWithoutMission() {
        when(familyRepository.findActiveIds()).thenReturn(List.of(1L));
        when(weeklyMissionSelector.select(1L, true)).thenReturn(new Selection(null, null, MatchOutcome.SKIPPED));

        scheduler.refreshWeeklyRecommendations();

        verifyNoInteractions(familyMissionRecommendationService);
    }

    @Test
    @DisplayName("AI를 쓸 수 없으면 남은 가족은 답변 판단 없이 고른다.")
    void refreshWeeklyRecommendationsStopsAnswerMatchWhenAiUnavailable() {
        when(familyRepository.findActiveIds()).thenReturn(List.of(1L, 2L, 3L));
        when(weeklyMissionSelector.select(1L, true)).thenReturn(new Selection(recommendation, null, MatchOutcome.UNAVAILABLE));
        when(weeklyMissionSelector.select(anyLong(), eq(false))).thenReturn(new Selection(recommendation, null, MatchOutcome.SKIPPED));

        scheduler.refreshWeeklyRecommendations();

        verify(weeklyMissionSelector).select(1L, true);
        verify(weeklyMissionSelector).select(2L, false);
        verify(weeklyMissionSelector).select(3L, false);
    }

    @Test
    @DisplayName("답변 판단이 연달아 3번 실패하면 남은 가족은 답변 판단 없이 고른다.")
    void refreshWeeklyRecommendationsStopsAnswerMatchAfterConsecutiveFailures() {
        when(familyRepository.findActiveIds()).thenReturn(List.of(1L, 2L, 3L, 4L, 5L));
        when(weeklyMissionSelector.select(1L, true)).thenReturn(new Selection(recommendation, null, MatchOutcome.FAILED));
        when(weeklyMissionSelector.select(2L, true)).thenReturn(new Selection(recommendation, null, MatchOutcome.FAILED));
        when(weeklyMissionSelector.select(3L, true)).thenReturn(new Selection(recommendation, null, MatchOutcome.FAILED));
        when(weeklyMissionSelector.select(anyLong(), eq(false))).thenReturn(new Selection(recommendation, null, MatchOutcome.SKIPPED));

        scheduler.refreshWeeklyRecommendations();

        verify(weeklyMissionSelector).select(4L, false);
        verify(weeklyMissionSelector).select(5L, false);
    }

    @Test
    @DisplayName("실패 사이에 판단이 성공하면 연속 실패 횟수를 다시 센다.")
    void refreshWeeklyRecommendationsResetsFailureCountAfterSuccess() {
        when(familyRepository.findActiveIds()).thenReturn(List.of(1L, 2L, 3L, 4L, 5L));
        when(weeklyMissionSelector.select(1L, true)).thenReturn(new Selection(recommendation, null, MatchOutcome.FAILED));
        when(weeklyMissionSelector.select(2L, true)).thenReturn(new Selection(recommendation, null, MatchOutcome.FAILED));
        when(weeklyMissionSelector.select(3L, true)).thenReturn(new Selection(recommendation, null, MatchOutcome.NO_MATCH));
        when(weeklyMissionSelector.select(4L, true)).thenReturn(new Selection(recommendation, null, MatchOutcome.FAILED));
        when(weeklyMissionSelector.select(5L, true)).thenReturn(new Selection(recommendation, null, MatchOutcome.FAILED));

        scheduler.refreshWeeklyRecommendations();

        verify(weeklyMissionSelector, never()).select(anyLong(), eq(false));
    }

    @Test
    @DisplayName("가족이 없으면 미션을 고르지 않는다.")
    void refreshWeeklyRecommendationsDoesNothingWhenNoFamiliesExist() {
        when(familyRepository.findActiveIds()).thenReturn(List.of());

        scheduler.refreshWeeklyRecommendations();

        verify(weeklyMissionSelector, never()).select(anyLong(), anyBoolean());
        verifyNoInteractions(familyMissionRecommendationService);
    }
}
