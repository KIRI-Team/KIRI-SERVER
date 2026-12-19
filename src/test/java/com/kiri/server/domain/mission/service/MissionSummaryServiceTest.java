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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
        givenPending(mission(1L, SHORT));

        missionSummaryService.summarizePending();

        verify(aiService, never()).summarizeMission(anyString(), anyString());
        verify(missionRepository).updateSummaryIfUnchanged(1L, SHORT, null, DescriptionSummaryStatus.NOT_NEEDED);
    }

    @Test
    @DisplayName("문장 중간에서 끊기는 설명은 AI로 요약해 읽었던 원문 조건으로 저장한다.")
    void summarizePending_truncated() {
        Mission mission = mission(1L, LONG);
        givenPending(mission);
        when(aiService.summarizeMission(mission.getTitle(), LONG)).thenReturn("동시대 미술 전시를 볼 수 있는 미술관이다.");

        missionSummaryService.summarizePending();

        verify(missionRepository).updateSummaryIfUnchanged(
                1L, LONG, "동시대 미술 전시를 볼 수 있는 미술관이다.", DescriptionSummaryStatus.SUMMARIZED);
    }

    @Test
    @DisplayName("AI 응답이 올바르지 않으면 실패 횟수를 올리고 다음 미션을 계속 요약한다.")
    void summarizePending_invalidResponse() {
        givenPending(mission(1L, LONG), mission(2L, LONG));
        when(aiService.summarizeMission(anyString(), anyString()))
                .thenThrow(new AiException(AiErrorCode.AI_RESPONSE_INVALID))
                .thenReturn("요약");

        missionSummaryService.summarizePending();

        verify(missionRepository).failSummaryIfUnchanged(1L, LONG, 3);
        verify(missionRepository).updateSummaryIfUnchanged(2L, LONG, "요약", DescriptionSummaryStatus.SUMMARIZED);
    }

    @Test
    @DisplayName("AI 요청 자체가 실패하면 실패 횟수를 올리고 이번 실행을 멈춘다.")
    void summarizePending_requestFailed() {
        givenPending(mission(1L, LONG), mission(2L, LONG));
        when(aiService.summarizeMission(anyString(), anyString()))
                .thenThrow(new AiException(AiErrorCode.AI_REQUEST_FAILED));

        missionSummaryService.summarizePending();

        verify(aiService, times(1)).summarizeMission(anyString(), anyString());
        verify(missionRepository).failSummaryIfUnchanged(1L, LONG, 3);
        verify(missionRepository, never()).failSummaryIfUnchanged(eq(2L), anyString(), anyInt());
    }

    @Test
    @DisplayName("AI 키가 없으면 실패 횟수를 늘리지 않고 이번 실행을 멈춘다.")
    void summarizePending_notConfigured() {
        givenPending(mission(1L, LONG), mission(2L, SHORT));
        when(aiService.summarizeMission(anyString(), anyString())).thenThrow(new AiException(AiErrorCode.AI_NOT_CONFIGURED));

        missionSummaryService.summarizePending();

        verify(missionRepository, never()).failSummaryIfUnchanged(anyLong(), anyString(), anyInt());
        verify(missionRepository, never()).updateSummaryIfUnchanged(anyLong(), any(), any(), any());
    }

    private void givenPending(Mission... missions) {
        when(missionRepository.findBySummaryStatusAndStatusInOrderByIdAsc(eq(DescriptionSummaryStatus.PENDING), any(), any()))
                .thenReturn(List.of(missions));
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
