package com.kiri.server.domain.mission.service;

import com.kiri.server.domain.mission.entity.Mission;
import com.kiri.server.domain.mission.enums.Category;
import com.kiri.server.domain.mission.enums.DescriptionSummaryStatus;
import com.kiri.server.domain.mission.enums.MissionType;
import com.kiri.server.domain.mission.repository.MissionRepository;
import com.kiri.server.global.ai.exception.AiException;
import com.kiri.server.global.ai.exception.code.AiErrorCode;
import com.kiri.server.global.ai.service.AiService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MissionSummaryServiceTest {

    private static final String SHORT = "서울숲은 뚝섬 일대에 조성된 도심 속 대형 공원이다.";
    private static final String LONG = "국립현대미술관 서울관은 경복궁과 북촌 사이 옛 국군기무사령부 터에 자리한 미술관으로 회화·설치·영상·디자인 등 "
            + "다양한 장르의 동시대 미술을 소개하는 기획 전시와 함께 어린이 대상 교육 프로그램도 꾸준히 운영하고 있다.";

    @Mock
    private MissionRepository missionRepository;

    @Mock
    private AiService aiService;

    private MissionSummaryService missionSummaryService;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactionTemplate = new TransactionTemplate(mock(PlatformTransactionManager.class));
        missionSummaryService = new MissionSummaryService(missionRepository, aiService, transactionTemplate);
    }

    @Test
    @DisplayName("잘리지 않는 설명은 AI를 부르지 않고 요약이 필요 없다고 표시한다.")
    void summarizePending_notTruncated() {
        Mission mission = mission(1L, SHORT);
        givenPending(mission);

        missionSummaryService.summarizePending();

        verify(aiService, never()).summarizeMission(anyString(), anyString());
        assertThat(mission.getSummaryStatus()).isEqualTo(DescriptionSummaryStatus.NOT_NEEDED);
    }

    @Test
    @DisplayName("문장 중간에서 끊기는 설명은 AI로 요약해 저장한다.")
    void summarizePending_truncated() {
        Mission mission = mission(1L, LONG);
        givenPending(mission);
        when(aiService.summarizeMission(mission.getTitle(), LONG)).thenReturn("동시대 미술 전시를 볼 수 있는 미술관이다.");

        missionSummaryService.summarizePending();

        assertThat(mission.getDescriptionSummary()).isEqualTo("동시대 미술 전시를 볼 수 있는 미술관이다.");
        assertThat(mission.getSummaryStatus()).isEqualTo(DescriptionSummaryStatus.SUMMARIZED);
    }

    @Test
    @DisplayName("AI 응답이 올바르지 않으면 실패 횟수만 늘리고 요약 대기를 유지한다.")
    void summarizePending_invalidResponse() {
        Mission mission = mission(1L, LONG);
        givenPending(mission);
        when(aiService.summarizeMission(anyString(), anyString())).thenThrow(new AiException(AiErrorCode.AI_RESPONSE_INVALID));

        missionSummaryService.summarizePending();

        assertThat(mission.getSummaryAttempts()).isEqualTo(1);
        assertThat(mission.getSummaryStatus()).isEqualTo(DescriptionSummaryStatus.PENDING);
    }

    @Test
    @DisplayName("AI 키가 없으면 실패 횟수를 늘리지 않고 이번 실행을 멈춘다.")
    void summarizePending_notConfigured() {
        Mission first = mission(1L, LONG);
        Mission second = mission(2L, SHORT);
        when(missionRepository.findBySummaryStatusAndStatusInOrderByIdAsc(eq(DescriptionSummaryStatus.PENDING), any(), any()))
                .thenReturn(List.of(first, second));
        when(aiService.summarizeMission(anyString(), anyString())).thenThrow(new AiException(AiErrorCode.AI_NOT_CONFIGURED));

        missionSummaryService.summarizePending();

        assertThat(first.getSummaryAttempts()).isZero();
        assertThat(second.getSummaryStatus()).isEqualTo(DescriptionSummaryStatus.PENDING);
    }

    @Test
    @DisplayName("요약하는 사이 원문이 바뀌었으면 이번 요약은 저장하지 않는다.")
    void summarizePending_descriptionChanged() {
        Mission loaded = mission(1L, LONG);
        Mission current = mission(1L, LONG + " 내용이 추가됐다.");
        when(missionRepository.findBySummaryStatusAndStatusInOrderByIdAsc(eq(DescriptionSummaryStatus.PENDING), any(), any()))
                .thenReturn(List.of(loaded));
        when(missionRepository.findById(1L)).thenReturn(Optional.of(current));
        when(aiService.summarizeMission(anyString(), anyString())).thenReturn("요약");

        missionSummaryService.summarizePending();

        assertThat(current.getDescriptionSummary()).isNull();
        assertThat(current.getSummaryStatus()).isEqualTo(DescriptionSummaryStatus.PENDING);
    }

    private void givenPending(Mission mission) {
        when(missionRepository.findBySummaryStatusAndStatusInOrderByIdAsc(eq(DescriptionSummaryStatus.PENDING), any(), any()))
                .thenReturn(List.of(mission));
        when(missionRepository.findById(mission.getId())).thenReturn(Optional.of(mission));
    }

    private Mission mission(Long id, String description) {
        Mission mission = Mission.builder()
                .title("국립현대미술관 관람하기").description(description)
                .category(Category.EXHIBITION).missionType(MissionType.PERMANENT)
                .build();
        ReflectionTestUtils.setField(mission, "id", id);
        return mission;
    }
}
