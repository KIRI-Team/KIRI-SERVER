package com.kiri.server.domain.mission.service;

import com.kiri.server.domain.mission.converter.MissionDescriptionSummarizer;
import com.kiri.server.domain.mission.dto.AnswerMatchDTO;
import com.kiri.server.domain.mission.dto.MissionResDTO;
import com.kiri.server.domain.mission.enums.Category;
import com.kiri.server.domain.mission.repository.FamilyMissionRecommendationRepository;
import com.kiri.server.domain.mission.service.WeeklyMissionSelector.MatchOutcome;
import com.kiri.server.domain.mission.service.WeeklyMissionSelector.Selection;
import com.kiri.server.domain.question.entity.FamilyQuestion;
import com.kiri.server.domain.question.entity.MemberAnswer;
import com.kiri.server.domain.question.entity.Question;
import com.kiri.server.domain.question.repository.MemberAnswerRepository;
import com.kiri.server.global.ai.exception.AiException;
import com.kiri.server.global.ai.exception.code.AiErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WeeklyMissionSelectorTest {

    private static final Long FAMILY_ID = 1L;

    // 2026-12-23(수) 10:00 KST
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-23T01:00:00Z"), ZoneId.of("Asia/Seoul"));
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);
    private static final LocalDateTime WEEK_START = LocalDate.of(2026, 12, 21).atStartOfDay();

    @Mock
    private MissionRecommendationService missionRecommendationService;

    @Mock
    private MemberAnswerRepository memberAnswerRepository;

    @Mock
    private FamilyMissionRecommendationRepository familyMissionRecommendationRepository;

    @Mock
    private AnswerMissionMatcher answerMissionMatcher;

    private WeeklyMissionSelector weeklyMissionSelector;

    private final MissionResDTO.Recommendation first = recommendation(1L, "0.9");
    private final MissionResDTO.Recommendation second = recommendation(2L, "0.7");

    @BeforeEach
    void setUp() {
        TransactionTemplate transactionTemplate = new TransactionTemplate(mock(PlatformTransactionManager.class));
        weeklyMissionSelector = new WeeklyMissionSelector(missionRecommendationService, memberAnswerRepository,
                familyMissionRecommendationRepository, answerMissionMatcher, transactionTemplate, CLOCK);
    }

    @Test
    @DisplayName("답변과 이어지는 미션이 있으면 추천 점수가 낮아도 그 미션을 고르고 답변을 근거로 남긴다.")
    void select_matched() {
        givenCandidates(first, second);
        givenRecentBasisQuestions(30L);
        givenAnswers(
                answer(301L, 30L, "지난번에 근거로 쓴 질문", "최근에 쓴 답변"),
                answer(101L, 10L, "이번 겨울에 꼭 해보고 싶은 것은?", "스케이트 타기"),
                answer(102L, 10L, "이번 겨울에 꼭 해보고 싶은 것은?", "   "),
                answer(201L, 20L, "요즘 가장 먹고 싶은 음식은?", "떡볶이"));

        List<AnswerMatchDTO.MissionCandidate> expectedMissions = List.of(missionCandidate(first), missionCandidate(second));
        List<AnswerMatchDTO.AnswerCandidate> expectedAnswers = List.of(
                new AnswerMatchDTO.AnswerCandidate(101L, 10L, "이번 겨울에 꼭 해보고 싶은 것은?", "스케이트 타기"),
                new AnswerMatchDTO.AnswerCandidate(201L, 20L, "요즘 가장 먹고 싶은 음식은?", "떡볶이"));
        when(answerMissionMatcher.match(expectedMissions, expectedAnswers))
                .thenReturn(Optional.of(new AnswerMatchDTO.Match(2L, 201L)));

        Selection selection = weeklyMissionSelector.select(FAMILY_ID, true);

        assertThat(selection.recommendation()).isEqualTo(second);
        assertThat(selection.basisAnswerId()).isEqualTo(201L);
        assertThat(selection.outcome()).isEqualTo(MatchOutcome.MATCHED);
    }

    @Test
    @DisplayName("이어지는 미션이 없으면 추천 점수 1위를 근거 없이 고른다.")
    void select_noMatch() {
        givenCandidates(first, second);
        givenRecentBasisQuestions();
        givenAnswers(answer(101L, 10L, "이번 겨울에 꼭 해보고 싶은 것은?", "스케이트 타기"));
        when(answerMissionMatcher.match(anyList(), anyList())).thenReturn(Optional.empty());

        Selection selection = weeklyMissionSelector.select(FAMILY_ID, true);

        assertThat(selection.recommendation()).isEqualTo(first);
        assertThat(selection.basisAnswerId()).isNull();
        assertThat(selection.outcome()).isEqualTo(MatchOutcome.NO_MATCH);
    }

    @ParameterizedTest
    @CsvSource({"99, 101", "2, 999"})
    @DisplayName("판단 결과의 미션이나 답변이 후보에 없으면 버리고 추천 점수 1위를 고른다.")
    void select_unknownIds(Long missionId, Long answerId) {
        givenCandidates(first, second);
        givenRecentBasisQuestions();
        givenAnswers(answer(101L, 10L, "이번 겨울에 꼭 해보고 싶은 것은?", "스케이트 타기"));
        when(answerMissionMatcher.match(anyList(), anyList()))
                .thenReturn(Optional.of(new AnswerMatchDTO.Match(missionId, answerId)));

        Selection selection = weeklyMissionSelector.select(FAMILY_ID, true);

        assertThat(selection.recommendation()).isEqualTo(first);
        assertThat(selection.basisAnswerId()).isNull();
        assertThat(selection.outcome()).isEqualTo(MatchOutcome.FAILED);
    }

    @ParameterizedTest
    @EnumSource(value = AiErrorCode.class, names = {"AI_NOT_CONFIGURED", "AI_RATE_LIMIT_EXCEEDED"})
    @DisplayName("AI 키가 없거나 한도를 넘으면 추천 점수 1위를 고르고 AI를 쓸 수 없다고 알린다.")
    void select_aiUnavailable(AiErrorCode errorCode) {
        givenCandidates(first, second);
        givenRecentBasisQuestions();
        givenAnswers(answer(101L, 10L, "이번 겨울에 꼭 해보고 싶은 것은?", "스케이트 타기"));
        when(answerMissionMatcher.match(anyList(), anyList())).thenThrow(new AiException(errorCode));

        Selection selection = weeklyMissionSelector.select(FAMILY_ID, true);

        assertThat(selection.recommendation()).isEqualTo(first);
        assertThat(selection.basisAnswerId()).isNull();
        assertThat(selection.outcome()).isEqualTo(MatchOutcome.UNAVAILABLE);
    }

    @ParameterizedTest
    @EnumSource(value = AiErrorCode.class, names = {"AI_REQUEST_FAILED", "AI_RESPONSE_EMPTY", "AI_RESPONSE_INVALID"})
    @DisplayName("AI 요청이 실패하거나 응답이 잘못되면 추천 점수 1위를 근거 없이 고른다.")
    void select_aiFailed(AiErrorCode errorCode) {
        givenCandidates(first, second);
        givenRecentBasisQuestions();
        givenAnswers(answer(101L, 10L, "이번 겨울에 꼭 해보고 싶은 것은?", "스케이트 타기"));
        when(answerMissionMatcher.match(anyList(), anyList())).thenThrow(new AiException(errorCode));

        Selection selection = weeklyMissionSelector.select(FAMILY_ID, true);

        assertThat(selection.recommendation()).isEqualTo(first);
        assertThat(selection.basisAnswerId()).isNull();
        assertThat(selection.outcome()).isEqualTo(MatchOutcome.FAILED);
    }

    @Test
    @DisplayName("답변 판단을 쓰지 않으면 답변을 조회하지 않고 추천 점수 1위를 고른다.")
    void select_withoutAnswerMatch() {
        givenCandidates(first, second);

        Selection selection = weeklyMissionSelector.select(FAMILY_ID, false);

        assertThat(selection.recommendation()).isEqualTo(first);
        assertThat(selection.basisAnswerId()).isNull();
        assertThat(selection.outcome()).isEqualTo(MatchOutcome.SKIPPED);
        verifyNoInteractions(memberAnswerRepository, familyMissionRecommendationRepository, answerMissionMatcher);
    }

    @Test
    @DisplayName("근거로 쓸 답변이 없으면 판단하지 않고 추천 점수 1위를 고른다.")
    void select_noAnswers() {
        givenCandidates(first, second);
        givenRecentBasisQuestions(30L);
        givenAnswers(answer(301L, 30L, "지난번에 근거로 쓴 질문", "최근에 쓴 답변"));

        Selection selection = weeklyMissionSelector.select(FAMILY_ID, true);

        assertThat(selection.recommendation()).isEqualTo(first);
        assertThat(selection.outcome()).isEqualTo(MatchOutcome.SKIPPED);
        verifyNoInteractions(answerMissionMatcher);
    }

    @Test
    @DisplayName("후보 미션이 없으면 고르지 않고 답변도 조회하지 않는다.")
    void select_noCandidates() {
        givenCandidates();

        Selection selection = weeklyMissionSelector.select(FAMILY_ID, true);

        assertThat(selection.recommendation()).isNull();
        assertThat(selection.basisAnswerId()).isNull();
        assertThat(selection.outcome()).isEqualTo(MatchOutcome.SKIPPED);
        verifyNoInteractions(memberAnswerRepository, familyMissionRecommendationRepository, answerMissionMatcher);
    }

    @Test
    @DisplayName("판단에는 최근 질문 순으로 답변을 최대 100개까지 넘긴다.")
    void select_answerLimit() {
        givenCandidates(first);
        givenRecentBasisQuestions();
        List<MemberAnswer> answers = new ArrayList<>();
        LongStream.rangeClosed(1, 120).forEach(id -> answers.add(answer(id, id, "질문 " + id, "답변 " + id)));
        givenAnswers(answers.toArray(MemberAnswer[]::new));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<AnswerMatchDTO.AnswerCandidate>> captor = ArgumentCaptor.forClass(List.class);
        when(answerMissionMatcher.match(anyList(), captor.capture())).thenReturn(Optional.empty());

        weeklyMissionSelector.select(FAMILY_ID, true);

        assertThat(captor.getValue()).hasSize(WeeklyMissionSelector.ANSWER_LIMIT);
        assertThat(captor.getValue().getFirst().answerId()).isEqualTo(1L);
        assertThat(captor.getValue().getLast().answerId()).isEqualTo(100L);
    }

    private void givenCandidates(MissionResDTO.Recommendation... recommendations) {
        when(missionRecommendationService.rankByFamilyId(FAMILY_ID, WeeklyMissionSelector.CANDIDATE_LIMIT))
                .thenReturn(List.of(recommendations));
    }

    private void givenRecentBasisQuestions(Long... familyQuestionIds) {
        when(familyMissionRecommendationRepository.findBasisFamilyQuestionIdsStartedSince(FAMILY_ID, WEEK_START.minusWeeks(4)))
                .thenReturn(List.of(familyQuestionIds));
    }

    private void givenAnswers(MemberAnswer... answers) {
        when(memberAnswerRepository.findBasisCandidates(FAMILY_ID, TODAY.minusDays(90), TODAY))
                .thenReturn(List.of(answers));
    }

    private static MissionResDTO.Recommendation recommendation(Long missionId, String score) {
        return MissionResDTO.Recommendation.builder()
                .missionId(missionId)
                .title("미션 " + missionId)
                .description("미션 " + missionId + " 소개입니다.")
                .category(Category.OUTDOOR)
                .score(new BigDecimal(score))
                .build();
    }

    private static AnswerMatchDTO.MissionCandidate missionCandidate(MissionResDTO.Recommendation recommendation) {
        return new AnswerMatchDTO.MissionCandidate(recommendation.missionId(), recommendation.title(),
                recommendation.category(), MissionDescriptionSummarizer.summarize(recommendation.description()));
    }

    private static MemberAnswer answer(Long answerId, Long familyQuestionId, String question, String content) {
        FamilyQuestion familyQuestion = FamilyQuestion.builder()
                .id(familyQuestionId)
                .question(Question.builder().content(question).build())
                .build();
        return MemberAnswer.builder().id(answerId).familyQuestion(familyQuestion).content(content).build();
    }
}
