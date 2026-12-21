package com.kiri.server.domain.mission.service;

import com.kiri.server.domain.family.entity.Family;
import com.kiri.server.domain.family.exception.FamilyException;
import com.kiri.server.domain.family.repository.FamilyRepository;
import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.member.exception.MemberException;
import com.kiri.server.domain.member.repository.MemberRepository;
import com.kiri.server.domain.mission.dto.MissionResDTO;
import com.kiri.server.domain.mission.entity.FamilyMissionRecommendation;
import com.kiri.server.domain.mission.entity.Mission;
import com.kiri.server.domain.mission.enums.MissionStatus;
import com.kiri.server.domain.mission.exception.MissionException;
import com.kiri.server.domain.mission.repository.FamilyMissionRecommendationRepository;
import com.kiri.server.domain.mission.repository.MissionRepository;
import com.kiri.server.domain.notification.service.NotificationService;
import com.kiri.server.domain.question.entity.FamilyQuestion;
import com.kiri.server.domain.question.entity.MemberAnswer;
import com.kiri.server.domain.question.repository.MemberAnswerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FamilyMissionRecommendationServiceTest {

    @InjectMocks
    private FamilyMissionRecommendationService familyMissionRecommendationService;

    @Mock
    private FamilyMissionRecommendationRepository familyMissionRecommendationRepository;

    @Mock
    private FamilyRepository familyRepository;

    @Mock
    private MissionRepository missionRepository;

    @Mock
    private MemberRepository memberRepository;

    @Mock
    private MissionRecommendationService missionRecommendationService;

    @Mock
    private NotificationService notificationService;

    @Mock
    private MemberAnswerRepository memberAnswerRepository;

    private Family family;
    private Member member;

    private static final Long FAMILY_ID = 1L;
    private static final Long MEMBER_ID = 1L;

    @BeforeEach
    void setUp() {
        family = mock(Family.class);
        member = mock(Member.class);
    }

    @Test
    @DisplayName("고른 미션을 이번 주 가족 미션으로 저장한다.")
    void saveWeeklyMissionSavesSelectedMission() {
        Mission mission = createMission(2L);

        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.of(family));
        when(missionRepository.findById(2L)).thenReturn(Optional.of(mission));

        familyMissionRecommendationService.saveWeeklyMission(FAMILY_ID, createRecommendation(2L, "0.9"), null);

        ArgumentCaptor<FamilyMissionRecommendation> captor = ArgumentCaptor.forClass(FamilyMissionRecommendation.class);

        verify(familyMissionRecommendationRepository).save(captor.capture());

        FamilyMissionRecommendation savedRecommendation = captor.getValue();

        assertEquals(2L, savedRecommendation.getMission().getId());
        assertEquals(new BigDecimal("0.9"), savedRecommendation.getRecommendationScore());
        assertEquals(1, savedRecommendation.getRecommendationRank());
        assertNull(savedRecommendation.getBasisAnswer());

        assertNotNull(savedRecommendation.getStartedAt());
        assertNotNull(savedRecommendation.getEndedAt());
        assertEquals(savedRecommendation.getStartedAt().plusWeeks(1), savedRecommendation.getEndedAt());

        verify(notificationService).createWeeklyMissionNotifications(family, mission, savedRecommendation.getStartedAt().toLocalDate());
        verifyNoInteractions(memberAnswerRepository);
    }

    @Test
    @DisplayName("근거 답변이 이 가족의 질문에 단 답변이면 함께 저장한다.")
    void saveWeeklyMissionRecordsBasisAnswer() {
        Mission mission = mock(Mission.class);
        MemberAnswer answer = createAnswer(30L, FAMILY_ID);

        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.of(family));
        when(missionRepository.findById(2L)).thenReturn(Optional.of(mission));
        when(memberAnswerRepository.findById(30L)).thenReturn(Optional.of(answer));

        familyMissionRecommendationService.saveWeeklyMission(FAMILY_ID, createRecommendation(2L, "0.7"), 30L);

        ArgumentCaptor<FamilyMissionRecommendation> captor = ArgumentCaptor.forClass(FamilyMissionRecommendation.class);
        verify(familyMissionRecommendationRepository).save(captor.capture());

        assertEquals(answer, captor.getValue().getBasisAnswer());
    }

    @Test
    @DisplayName("근거 답변이 다른 가족의 답변이거나 없으면 근거 없이 저장한다.")
    void saveWeeklyMissionIgnoresForeignOrMissingBasis() {
        Mission mission = mock(Mission.class);
        MemberAnswer foreignAnswer = createAnswer(30L, 99L);

        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.of(family));
        when(missionRepository.findById(2L)).thenReturn(Optional.of(mission));
        when(memberAnswerRepository.findById(30L)).thenReturn(Optional.of(foreignAnswer));
        when(memberAnswerRepository.findById(31L)).thenReturn(Optional.empty());

        familyMissionRecommendationService.saveWeeklyMission(FAMILY_ID, createRecommendation(2L, "0.7"), 30L);
        familyMissionRecommendationService.saveWeeklyMission(FAMILY_ID, createRecommendation(2L, "0.7"), 31L);

        ArgumentCaptor<FamilyMissionRecommendation> captor = ArgumentCaptor.forClass(FamilyMissionRecommendation.class);
        verify(familyMissionRecommendationRepository, times(2)).save(captor.capture());

        assertThat(captor.getAllValues()).extracting(FamilyMissionRecommendation::getBasisAnswer).containsOnlyNulls();
    }

    @Test
    @DisplayName("이번 주 미션이 이미 있으면 저장하지 않는다.")
    void saveWeeklyMissionSkipsWhenAlreadySaved() {
        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.of(family));
        when(familyMissionRecommendationRepository.existsByFamilyIdAndStartedAt(eq(FAMILY_ID), any(LocalDateTime.class))).thenReturn(true);

        familyMissionRecommendationService.saveWeeklyMission(FAMILY_ID, createRecommendation(2L, "0.9"), 30L);

        verify(familyMissionRecommendationRepository, never()).save(any(FamilyMissionRecommendation.class));
        verifyNoInteractions(missionRepository, memberAnswerRepository, notificationService);
    }

    @Test
    @DisplayName("고른 미션이 없으면 저장하지 않는다.")
    void saveWeeklyMissionDoesNothingWhenRecommendationIsNull() {
        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.of(family));

        familyMissionRecommendationService.saveWeeklyMission(FAMILY_ID, null, null);

        verify(familyMissionRecommendationRepository, never()).save(any(FamilyMissionRecommendation.class));

        verify(missionRepository, never()).findById(anyLong());
    }

    @Test
    @DisplayName("존재하지 않는 가족이면 추천 데이터를 저장하지 않고 예외를 발생시킨다.")
    void saveWeeklyMissionThrowsExceptionWhenFamilyNotFound() {
        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.empty());

        assertThrows(FamilyException.class, () -> familyMissionRecommendationService.saveWeeklyMission(FAMILY_ID, createRecommendation(1L, "0.9"), null));

        verify(familyMissionRecommendationRepository, never()).save(any(FamilyMissionRecommendation.class));
    }

    @Test
    @DisplayName("추천 대상 미션이 존재하지 않으면 예외를 발생시킨다.")
    void saveWeeklyMissionThrowsExceptionWhenMissionNotFound() {
        when(familyRepository.findById(FAMILY_ID)).thenReturn(Optional.of(family));

        when(missionRepository.findById(1L)).thenReturn(Optional.empty());

        assertThrows(MissionException.class, () -> familyMissionRecommendationService.saveWeeklyMission(FAMILY_ID, createRecommendation(1L, "0.9"), null));

        verify(familyMissionRecommendationRepository, never()).save(any(FamilyMissionRecommendation.class));
    }

    @Test
    @DisplayName("회원 ID로 해당 가족의 추천 미션을 조회한다.")
    void getRecommendationsByMemberIdReturnsFamilyRecommendation() {
        Mission mission = createMission(1L);

        FamilyMissionRecommendation recommendation = mock(FamilyMissionRecommendation.class);

        when(memberRepository.findByIdAndDeletedAtIsNull(MEMBER_ID)).thenReturn(Optional.of(member));

        when(member.getFamily()).thenReturn(family);
        when(family.getId()).thenReturn(FAMILY_ID);

        when(familyMissionRecommendationRepository.findFirstByFamilyIdAndStartedAtLessThanEqualAndEndedAtGreaterThanOrderByStartedAtDesc(eq(FAMILY_ID), any(LocalDateTime.class), any(LocalDateTime.class))).thenReturn(Optional.of(recommendation));

        when(recommendation.getMission()).thenReturn(mission);
        when(recommendation.getRecommendationScore()).thenReturn(new BigDecimal("0.9"));

        MissionResDTO.Recommendation result = familyMissionRecommendationService.getRecommendationsByMemberId(MEMBER_ID);

        assertNotNull(result);
        assertEquals(1L, result.missionId());
        assertEquals(new BigDecimal("0.9"), result.score());
    }

    @Test
    @DisplayName("존재하지 않는 회원이면 예외를 발생시킨다.")
    void getRecommendationsByMemberIdThrowsExceptionWhenMemberNotFound() {
        when(memberRepository.findByIdAndDeletedAtIsNull(MEMBER_ID)).thenReturn(Optional.empty());

        assertThrows(MemberException.class, () -> familyMissionRecommendationService.getRecommendationsByMemberId(MEMBER_ID));

        verify(familyMissionRecommendationRepository, never()).findFirstByFamilyIdAndStartedAtLessThanEqualAndEndedAtGreaterThanOrderByStartedAtDesc(anyLong(), any(LocalDateTime.class), any(LocalDateTime.class));
    }

    @Test
    @DisplayName("가족에 저장된 추천 미션이 없으면 null을 반환한다.")
    void getRecommendationsByMemberIdReturnsNullWhenRecommendationNotFound() {
        when(memberRepository.findByIdAndDeletedAtIsNull(MEMBER_ID)).thenReturn(Optional.of(member));

        when(member.getFamily()).thenReturn(family);
        when(family.getId()).thenReturn(FAMILY_ID);

        when(familyMissionRecommendationRepository.findFirstByFamilyIdAndStartedAtLessThanEqualAndEndedAtGreaterThanOrderByStartedAtDesc(eq(FAMILY_ID), any(LocalDateTime.class), any(LocalDateTime.class))).thenReturn(Optional.empty());

        MissionResDTO.Recommendation result = familyMissionRecommendationService.getRecommendationsByMemberId(MEMBER_ID);

        assertNull(result);
    }

    @Test
    @DisplayName("추천 근거 답변이 있으면 그 답변으로 추천 사유 문장을 만든다.")
    void getRecommendationsByMemberIdReturnsAnswerReason() {
        Mission mission = createMission(1L);
        Member author = Member.builder().id(3L).nickname("마마").family(family).build();
        FamilyMissionRecommendation recommendation = createWeeklyRecommendation(mission);
        recommendation.recordBasis(MemberAnswer.builder().id(30L).member(author).content("한강 보면서 천천히 걷기").build());

        when(memberRepository.findByIdAndDeletedAtIsNull(MEMBER_ID)).thenReturn(Optional.of(member));
        when(member.getFamily()).thenReturn(family);
        when(family.getId()).thenReturn(FAMILY_ID);
        when(familyMissionRecommendationRepository.findFirstByFamilyIdAndStartedAtLessThanEqualAndEndedAtGreaterThanOrderByStartedAtDesc(eq(FAMILY_ID), any(LocalDateTime.class), any(LocalDateTime.class))).thenReturn(Optional.of(recommendation));

        MissionResDTO.Recommendation result = familyMissionRecommendationService.getRecommendationsByMemberId(MEMBER_ID);

        assertEquals(1L, result.missionId());
        assertEquals("마마가 \"한강 보면서 천천히 걷기\"라고 답해서 추천했어요", result.recommendationReason());
    }

    @Test
    @DisplayName("미션이 교체되면 이전 미션의 추천 근거 답변을 지운다.")
    void replaceWeeklyMissionClearsBasis() {
        Mission currentMission = createMission(1L);
        when(currentMission.getStatus()).thenReturn(MissionStatus.CANCELLED);
        Mission replacementMission = createMission(2L);

        FamilyMissionRecommendation recommendation = createWeeklyRecommendation(currentMission);
        recommendation.recordBasis(MemberAnswer.builder().id(30L).content("한강 보면서 천천히 걷기").build());

        when(familyMissionRecommendationRepository.findCurrentRecommendationForUpdate(eq(FAMILY_ID), any(LocalDateTime.class))).thenReturn(Optional.of(recommendation));
        when(missionRecommendationService.recommendByFamilyId(FAMILY_ID, 1L)).thenReturn(List.of(createRecommendation(2L, "0.95")));
        when(missionRepository.findById(2L)).thenReturn(Optional.of(replacementMission));

        familyMissionRecommendationService.replaceWeeklyMission(FAMILY_ID);

        assertEquals(2L, recommendation.getMission().getId());
        assertNull(recommendation.getBasisAnswer());
    }

    @Test
    @DisplayName("기존 미션이 취소되면 대체 미션으로 변경한다.")
    void replaceWeeklyMissionCancelledMission() {
        Mission currentMission = createMission(1L);
        when(currentMission.getStatus()).thenReturn(MissionStatus.CANCELLED);

        Mission replacementMission = createMission(2L);

        FamilyMissionRecommendation recommendation = createWeeklyRecommendation(currentMission);

        LocalDateTime startedAt = recommendation.getStartedAt();
        LocalDateTime endedAt = recommendation.getEndedAt();

        MissionResDTO.Recommendation replacement = createRecommendation(2L, "0.95");

        when(familyMissionRecommendationRepository.findCurrentRecommendationForUpdate(eq(FAMILY_ID), any(LocalDateTime.class))).thenReturn(Optional.of(recommendation));

        when(missionRecommendationService.recommendByFamilyId(FAMILY_ID, 1L)).thenReturn(List.of(replacement));

        when(missionRepository.findById(2L)).thenReturn(Optional.of(replacementMission));

        familyMissionRecommendationService.replaceWeeklyMission(FAMILY_ID);

        assertEquals(2L, recommendation.getMission().getId());
        assertEquals(new BigDecimal("0.95"), recommendation.getRecommendationScore());

        assertEquals(startedAt, recommendation.getStartedAt());
        assertEquals(endedAt, recommendation.getEndedAt());

        verify(missionRecommendationService).recommendByFamilyId(FAMILY_ID, 1L);

        verify(notificationService).createMissionChangedNotifications(family, replacementMission, startedAt.toLocalDate());
    }

    @Test
    @DisplayName("기존 미션이 종료되면 대체 미션으로 변경한다.")
    void replaceWeeklyMissionEndedMission() {
        Mission currentMission = createMission(1L);
        when(currentMission.getStatus()).thenReturn(MissionStatus.ENDED);

        Mission replacementMission = createMission(2L);

        FamilyMissionRecommendation recommendation = createWeeklyRecommendation(currentMission);

        MissionResDTO.Recommendation replacement = createRecommendation(2L, "0.9");

        when(familyMissionRecommendationRepository.findCurrentRecommendationForUpdate(eq(FAMILY_ID), any(LocalDateTime.class))).thenReturn(Optional.of(recommendation));

        when(missionRecommendationService.recommendByFamilyId(FAMILY_ID, 1L)).thenReturn(List.of(replacement));

        when(missionRepository.findById(2L)).thenReturn(Optional.of(replacementMission));

        familyMissionRecommendationService.replaceWeeklyMission(FAMILY_ID);

        assertEquals(2L, recommendation.getMission().getId());

        verify(notificationService).createMissionChangedNotifications(eq(family), eq(replacementMission), any());
    }

    @Test
    @DisplayName("기존 미션이 진행 중이면 대체 미션으로 변경하지 않는다.")
    void replaceWeeklyMissionActiveMission() {
        Mission currentMission = createMission(1L);
        when(currentMission.getStatus()).thenReturn(MissionStatus.ACTIVE);

        FamilyMissionRecommendation recommendation = createWeeklyRecommendation(currentMission);

        when(familyMissionRecommendationRepository.findCurrentRecommendationForUpdate(eq(FAMILY_ID), any(LocalDateTime.class))).thenReturn(Optional.of(recommendation));

        familyMissionRecommendationService.replaceWeeklyMission(FAMILY_ID);

        assertEquals(1L, recommendation.getMission().getId());

        verify(missionRecommendationService, never()).recommendByFamilyId(anyLong(), anyLong());

        verify(notificationService, never()).createMissionChangedNotifications(any(), any(), any());
    }

    @Test
    @DisplayName("이미 완료된 추천 미션은 교체하지 않는다.")
    void replaceWeeklyMissionCompletedRecommendation() {
        Mission currentMission = mock(Mission.class);

        FamilyMissionRecommendation recommendation = createWeeklyRecommendation(currentMission);
        recommendation.markCompleted(LocalDateTime.now());

        when(familyMissionRecommendationRepository.findCurrentRecommendationForUpdate(eq(FAMILY_ID), any(LocalDateTime.class))).thenReturn(Optional.of(recommendation));

        familyMissionRecommendationService.replaceWeeklyMission(FAMILY_ID);

        assertThat(recommendation.getMission()).isEqualTo(currentMission);

        verify(missionRecommendationService, never()).recommendByFamilyId(anyLong(), anyLong());

        verify(notificationService, never()).createMissionChangedNotifications(any(), any(), any());
    }

    @Test
    @DisplayName("대체 미션이 없으면 기존 추천 미션을 유지한다.")
    void replaceWeeklyMissionNoReplacementMission() {
        Mission currentMission = createMission(1L);
        when(currentMission.getStatus()).thenReturn(MissionStatus.CANCELLED);

        FamilyMissionRecommendation recommendation = createWeeklyRecommendation(currentMission);

        when(familyMissionRecommendationRepository.findCurrentRecommendationForUpdate(eq(FAMILY_ID), any(LocalDateTime.class))).thenReturn(Optional.of(recommendation));

        when(missionRecommendationService.recommendByFamilyId(FAMILY_ID, 1L)).thenReturn(List.of());

        familyMissionRecommendationService.replaceWeeklyMission(FAMILY_ID);

        assertEquals(1L, recommendation.getMission().getId());
        assertEquals(new BigDecimal("0.8"), recommendation.getRecommendationScore());

        verify(missionRepository, never()).findById(anyLong());

        verify(notificationService, never()).createMissionChangedNotifications(any(), any(), any());
    }

    @Test
    @DisplayName("현재 주간 추천 미션이 없으면 교체하지 않는다.")
    void replaceWeeklyMissionNoRecommendation() {
        when(familyMissionRecommendationRepository.findCurrentRecommendationForUpdate(eq(FAMILY_ID), any(LocalDateTime.class))).thenReturn(Optional.empty());

        familyMissionRecommendationService.replaceWeeklyMission(FAMILY_ID);

        verify(missionRecommendationService, never()).recommendByFamilyId(anyLong(), anyLong());

        verify(notificationService, never()).createMissionChangedNotifications(any(), any(), any());

        verify(missionRepository, never()).findById(anyLong());
    }

    @ParameterizedTest
    @EnumSource(
            value = MissionStatus.class,
            names = {"HIDDEN", "CHECK_REQUIRED", "DRAFT"}
    )
    @DisplayName("교체 대상이 아닌 미션 상태에서는 대체 미션으로 변경하지 않는다.")
    void replaceWeeklyMissionNotReplaceableStatus(MissionStatus status) {
        Mission currentMission = createMission(1L);
        when(currentMission.getStatus()).thenReturn(status);

        FamilyMissionRecommendation recommendation = createWeeklyRecommendation(currentMission);

        when(familyMissionRecommendationRepository.findCurrentRecommendationForUpdate(eq(FAMILY_ID), any(LocalDateTime.class))).thenReturn(Optional.of(recommendation));

        familyMissionRecommendationService.replaceWeeklyMission(FAMILY_ID);

        assertEquals(1L, recommendation.getMission().getId());
        assertEquals(new BigDecimal("0.8"), recommendation.getRecommendationScore());

        verify(missionRecommendationService, never()).recommendByFamilyId(anyLong(), anyLong());

        verify(notificationService, never()).createMissionChangedNotifications(any(), any(), any());
    }

    @Test
    @DisplayName("대체 미션이 존재하지 않으면 예외를 발생시킨다.")
    void replaceWeeklyMissionThrowsExceptionWhenReplacementNotFound() {
        Mission currentMission = createMission(1L);
        when(currentMission.getStatus()).thenReturn(MissionStatus.CANCELLED);

        FamilyMissionRecommendation recommendation = createWeeklyRecommendation(currentMission);

        MissionResDTO.Recommendation replacement = createRecommendation(2L, "0.95");

        when(familyMissionRecommendationRepository.findCurrentRecommendationForUpdate(eq(FAMILY_ID), any(LocalDateTime.class))).thenReturn(Optional.of(recommendation));

        when(missionRecommendationService.recommendByFamilyId(FAMILY_ID, 1L)).thenReturn(List.of(replacement));

        when(missionRepository.findById(2L)).thenReturn(Optional.empty());

        assertThrows(MissionException.class, () -> familyMissionRecommendationService.replaceWeeklyMission(FAMILY_ID));

        assertEquals(1L, recommendation.getMission().getId());
        assertEquals(new BigDecimal("0.8"), recommendation.getRecommendationScore());

        verify(notificationService, never()).createMissionChangedNotifications(any(), any(), any());
    }

    private Mission createMission(Long missionId) {
        Mission mission = mock(Mission.class);
        when(mission.getId()).thenReturn(missionId);
        return mission;
    }

    private MemberAnswer createAnswer(Long answerId, Long questionFamilyId) {
        Family questionFamily = mock(Family.class);
        when(questionFamily.getId()).thenReturn(questionFamilyId);
        FamilyQuestion familyQuestion = FamilyQuestion.builder().family(questionFamily).build();
        return MemberAnswer.builder().id(answerId).familyQuestion(familyQuestion).content("한강 보면서 천천히 걷기").build();
    }

    private MissionResDTO.Recommendation createRecommendation(Long missionId, String score) {
        return MissionResDTO.Recommendation.builder()
                .missionId(missionId)
                .score(new BigDecimal(score))
                .build();
    }

    private FamilyMissionRecommendation createWeeklyRecommendation(Mission mission) {
        LocalDateTime startedAt = LocalDateTime.now(ZoneId.of("Asia/Seoul"))
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .toLocalDate()
                .atStartOfDay();

        return FamilyMissionRecommendation.builder()
                .family(family)
                .mission(mission)
                .recommendationScore(new BigDecimal("0.8"))
                .recommendationRank(1)
                .startedAt(startedAt)
                .endedAt(startedAt.plusWeeks(1))
                .build();
    }
}