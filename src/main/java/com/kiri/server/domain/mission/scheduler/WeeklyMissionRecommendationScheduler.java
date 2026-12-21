package com.kiri.server.domain.mission.scheduler;

import com.kiri.server.domain.family.repository.FamilyRepository;
import com.kiri.server.domain.mission.service.FamilyMissionRecommendationService;
import com.kiri.server.domain.mission.service.WeeklyMissionSelector;
import com.kiri.server.domain.mission.service.WeeklyMissionSelector.MatchOutcome;
import com.kiri.server.domain.mission.service.WeeklyMissionSelector.Selection;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@RequiredArgsConstructor
public class WeeklyMissionRecommendationScheduler {

    // 답변 판단이 연달아 이만큼 실패하면 이번 실행의 남은 가족은 판단 없이 추천 점수 1위로 고른다
    static final int MAX_CONSECUTIVE_MATCH_FAILURES = 3;

    private final FamilyRepository familyRepository;
    private final WeeklyMissionSelector weeklyMissionSelector;
    private final FamilyMissionRecommendationService familyMissionRecommendationService;

    @Scheduled(cron = "0 5 0 * * MON", zone = "Asia/Seoul")
    public void refreshWeeklyRecommendations() {

        List<Long> familyIds = familyRepository.findActiveIds();

        log.info("주간 미션 추천 갱신 시작. 대상 가족 수: {}", familyIds.size());

        long startedNanos = System.nanoTime();
        boolean useAnswerMatch = true;
        int consecutiveFailures = 0;
        Map<MatchOutcome, Integer> outcomeCounts = new EnumMap<>(MatchOutcome.class);

        for (Long familyId : familyIds) {
            try {
                Selection selection = weeklyMissionSelector.select(familyId, useAnswerMatch);

                outcomeCounts.merge(selection.outcome(), 1, Integer::sum);

                if (selection.outcome() == MatchOutcome.FAILED) {
                    consecutiveFailures++;
                } else if (selection.outcome() == MatchOutcome.MATCHED || selection.outcome() == MatchOutcome.NO_MATCH) {
                    consecutiveFailures = 0;
                }

                if (useAnswerMatch && (selection.outcome() == MatchOutcome.UNAVAILABLE || consecutiveFailures >= MAX_CONSECUTIVE_MATCH_FAILURES)) {
                    useAnswerMatch = false;
                    log.warn("답변 판단을 멈추고 남은 가족은 추천 점수 1위로 고름. 판단 결과: {}, 연속 실패: {}", selection.outcome(), consecutiveFailures);
                }

                if (selection.recommendation() == null) {
                    log.info("가족 ID {} 추천할 미션이 없음", familyId);
                    continue;
                }

                familyMissionRecommendationService.saveWeeklyMission(familyId, selection.recommendation(), selection.basisAnswerId());

                log.info("가족 ID {} 추천 갱신 완료. 미션 ID: {}, 근거 답변 ID: {}, 답변 판단: {}", familyId, selection.recommendation().missionId(), selection.basisAnswerId(), selection.outcome());

            } catch (Exception e) {
                log.error("가족 ID {} 추천 갱신 실패", familyId, e);
            }
        }

        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos);

        log.info("주간 미션 추천 갱신 종료. 답변 판단 결과: {}, 걸린 시간: {}ms", outcomeCounts, elapsedMillis);
    }
}
