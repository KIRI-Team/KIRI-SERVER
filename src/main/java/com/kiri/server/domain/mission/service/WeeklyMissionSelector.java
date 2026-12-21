package com.kiri.server.domain.mission.service;

import com.kiri.server.domain.mission.converter.MissionDescriptionSummarizer;
import com.kiri.server.domain.mission.dto.AnswerMatchDTO;
import com.kiri.server.domain.mission.dto.MissionResDTO;
import com.kiri.server.domain.mission.repository.FamilyMissionRecommendationRepository;
import com.kiri.server.domain.question.entity.MemberAnswer;
import com.kiri.server.domain.question.repository.MemberAnswerRepository;
import com.kiri.server.global.ai.exception.AiException;
import com.kiri.server.global.ai.exception.code.AiErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 이번 주 가족 미션을 고른다.
 * 기존 추천 점수 상위 후보 중 가족 답변과 이어지는 미션이 있으면 그 미션을 먼저 고르고(질문 답변 1순위), 그 답변을 추천 근거로 남긴다.
 * 이어지는 미션이 없거나 판단에 실패하면 추천 점수 1위를 근거 없이 고른다.
 * 판단(AI 호출)은 DB 트랜잭션 밖에서 하고, 후보 조회만 짧은 트랜잭션으로 묶는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WeeklyMissionSelector {

    // 답변과 견줘 볼 후보 미션 수 (추천 점수 순)
    static final int CANDIDATE_LIMIT = 20;
    // 근거로 쓰는 답변의 질문 기간 (어제 질문까지. 답변은 질문 당일에만 고칠 수 있어 근거로 쓴 뒤 바뀌지 않는다)
    static final int ANSWER_DAYS = 90;
    // 최근 이 기간 안에 근거로 쓴 질문의 답변은 다시 쓰지 않는다 (같은 사유 박스가 연달아 뜨지 않게)
    static final int BASIS_REUSE_WEEKS = 4;
    // 판단에 넘기는 최대 답변 수 (최근 질문 순)
    static final int ANSWER_LIMIT = 100;

    // 이번 실행 동안 계속 실패할 오류 (키 없음, 한도 초과)
    private static final Set<AiErrorCode> UNAVAILABLE_CODES =
            EnumSet.of(AiErrorCode.AI_NOT_CONFIGURED, AiErrorCode.AI_RATE_LIMIT_EXCEEDED);

    private final MissionRecommendationService missionRecommendationService;
    private final MemberAnswerRepository memberAnswerRepository;
    private final FamilyMissionRecommendationRepository familyMissionRecommendationRepository;
    private final AnswerMissionMatcher answerMissionMatcher;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    /**
     * @param useAnswerMatch false면 답변 판단 없이 추천 점수 1위를 고른다 (이번 실행에서 AI를 멈췄을 때)
     */
    public Selection select(Long familyId, boolean useAnswerMatch) {
        Candidates candidates = transactionTemplate.execute(status -> loadCandidates(familyId, useAnswerMatch));

        if (candidates == null || candidates.missions().isEmpty()) {
            return new Selection(null, null, MatchOutcome.SKIPPED);
        }

        MissionResDTO.Recommendation top = candidates.missions().getFirst();

        if (candidates.answers().isEmpty()) {
            return new Selection(top, null, MatchOutcome.SKIPPED);
        }

        Optional<AnswerMatchDTO.Match> match;
        try {
            match = answerMissionMatcher.match(toMissionCandidates(candidates.missions()), candidates.answers());
        } catch (RuntimeException e) {
            if (e instanceof AiException aiException && UNAVAILABLE_CODES.contains(aiException.getErrorCode())) {
                log.warn("AI를 쓸 수 없어 추천 점수 1위로 고름. familyId={}, code={}", familyId, aiException.getErrorCode().getCode());
                return new Selection(top, null, MatchOutcome.UNAVAILABLE);
            }
            log.warn("답변-미션 판단 실패로 추천 점수 1위로 고름. familyId={}", familyId, e);
            return new Selection(top, null, MatchOutcome.FAILED);
        }

        if (match.isEmpty()) {
            return new Selection(top, null, MatchOutcome.NO_MATCH);
        }

        AnswerMatchDTO.Match picked = match.get();

        Optional<MissionResDTO.Recommendation> mission = candidates.missions().stream()
                .filter(candidate -> Objects.equals(candidate.missionId(), picked.missionId()))
                .findFirst();
        boolean knownAnswer = candidates.answers().stream()
                .anyMatch(answer -> Objects.equals(answer.answerId(), picked.answerId()));

        if (mission.isEmpty() || !knownAnswer) {
            log.warn("답변-미션 판단 결과가 후보에 없어 버림. familyId={}, missionId={}, answerId={}", familyId, picked.missionId(), picked.answerId());
            return new Selection(top, null, MatchOutcome.FAILED);
        }

        return new Selection(mission.get(), picked.answerId(), MatchOutcome.MATCHED);
    }

    private Candidates loadCandidates(Long familyId, boolean useAnswerMatch) {
        List<MissionResDTO.Recommendation> missions = missionRecommendationService.rankByFamilyId(familyId, CANDIDATE_LIMIT);

        if (missions.isEmpty() || !useAnswerMatch) {
            return new Candidates(missions, List.of());
        }
        return new Candidates(missions, loadAnswers(familyId));
    }

    private List<AnswerMatchDTO.AnswerCandidate> loadAnswers(Long familyId) {
        LocalDate today = LocalDate.now(clock);
        LocalDateTime weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay();

        Set<Long> recentBasisQuestionIds = new HashSet<>(familyMissionRecommendationRepository
                .findBasisFamilyQuestionIdsStartedSince(familyId, weekStart.minusWeeks(BASIS_REUSE_WEEKS)));

        return memberAnswerRepository.findBasisCandidates(familyId, today.minusDays(ANSWER_DAYS), today).stream()
                .filter(answer -> !recentBasisQuestionIds.contains(answer.getFamilyQuestion().getId()))
                .filter(answer -> answer.getContent() != null && !answer.getContent().isBlank())
                .limit(ANSWER_LIMIT)
                .map(WeeklyMissionSelector::toAnswerCandidate)
                .toList();
    }

    private static AnswerMatchDTO.AnswerCandidate toAnswerCandidate(MemberAnswer answer) {
        return new AnswerMatchDTO.AnswerCandidate(
                answer.getId(),
                answer.getFamilyQuestion().getId(),
                answer.getFamilyQuestion().getQuestion().getContent(),
                answer.getContent()
        );
    }

    private static List<AnswerMatchDTO.MissionCandidate> toMissionCandidates(List<MissionResDTO.Recommendation> missions) {
        return missions.stream()
                .map(mission -> new AnswerMatchDTO.MissionCandidate(
                        mission.missionId(),
                        mission.title(),
                        mission.category(),
                        MissionDescriptionSummarizer.summarize(mission.description())
                ))
                .toList();
    }

    /**
     * @param recommendation 고른 미션. 후보가 없으면 null
     * @param basisAnswerId  추천 근거 답변. 답변과 이어진 미션을 고르지 못했으면 null
     */
    public record Selection(MissionResDTO.Recommendation recommendation, Long basisAnswerId, MatchOutcome outcome) {
    }

    public enum MatchOutcome {
        // 판단하지 않음 (후보나 답변이 없거나, 이번 실행에서 AI를 멈춤)
        SKIPPED,
        // 답변과 이어지는 미션을 고름
        MATCHED,
        // 이어지는 미션이 없음
        NO_MATCH,
        // 요청 실패나 잘못된 응답
        FAILED,
        // 키 없음이나 한도 초과로 이번 실행 동안 AI를 쓸 수 없음
        UNAVAILABLE
    }

    private record Candidates(List<MissionResDTO.Recommendation> missions, List<AnswerMatchDTO.AnswerCandidate> answers) {
    }
}
