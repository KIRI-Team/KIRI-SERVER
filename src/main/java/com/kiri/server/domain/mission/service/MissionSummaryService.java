package com.kiri.server.domain.mission.service;

import com.kiri.server.domain.mission.converter.MissionDescriptionSummarizer;
import com.kiri.server.domain.mission.entity.Mission;
import com.kiri.server.domain.mission.enums.DescriptionSummaryStatus;
import com.kiri.server.domain.mission.enums.MissionStatus;
import com.kiri.server.domain.mission.repository.MissionRepository;
import com.kiri.server.global.ai.exception.AiException;
import com.kiri.server.global.ai.exception.code.AiErrorCode;
import com.kiri.server.global.ai.service.AiService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * 90자로 자르면 문장 중간에서 끊기는 미션 설명만 AI로 요약해 저장한다.
 * AI 호출은 DB 트랜잭션 밖에서 하고, 읽기와 쓰기만 각각 짧은 트랜잭션으로 묶는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MissionSummaryService {

    private static final int BATCH_SIZE = 30;
    private static final int MAX_ATTEMPTS = 3;
    private static final Set<MissionStatus> TARGET_STATUSES =
            EnumSet.of(MissionStatus.ACTIVE, MissionStatus.CHECK_REQUIRED, MissionStatus.DRAFT);
    private static final Set<AiErrorCode> STOP_CODES =
            EnumSet.of(AiErrorCode.AI_NOT_CONFIGURED, AiErrorCode.AI_RATE_LIMIT_EXCEEDED);

    private final MissionRepository missionRepository;
    private final AiService aiService;
    private final TransactionTemplate transactionTemplate;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public void summarizePending() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        try {
            summarizeBatch();
        } finally {
            running.set(false);
        }
    }

    private void summarizeBatch() {
        List<Target> targets = transactionTemplate.execute(status -> loadTargets());

        if (targets == null) {
            return;
        }

        for (Target target : targets) {
            if (!MissionDescriptionSummarizer.brief(target.description()).truncated()) {
                update(target, Mission::skipSummary);
                continue;
            }
            try {
                String summary = aiService.summarizeMission(target.title(), target.description());
                update(target, mission -> mission.applySummary(summary));
            } catch (AiException e) {
                if (STOP_CODES.contains(e.getErrorCode())) {
                    log.warn("미션 설명 요약 중단. code={}", e.getErrorCode().getCode());
                    return;
                }
                log.warn("미션 설명 요약 실패. missionId={}", target.id(), e);
                update(target, mission -> mission.failSummary(MAX_ATTEMPTS));
            }
        }
    }

    private List<Target> loadTargets() {
        return missionRepository.findBySummaryStatusAndStatusInOrderByIdAsc(
                        DescriptionSummaryStatus.PENDING, TARGET_STATUSES, Limit.of(BATCH_SIZE))
                .stream()
                .map(mission -> new Target(mission.getId(), mission.getTitle(), mission.getDescription()))
                .toList();
    }

    // 요약하는 사이 원문이 바뀌었으면 이번 결과는 버리고, 다음 실행에서 새 원문으로 다시 요약한다
    private void update(Target target, Consumer<Mission> action) {
        transactionTemplate.executeWithoutResult(status -> missionRepository.findById(target.id())
                .filter(mission -> mission.getSummaryStatus() == DescriptionSummaryStatus.PENDING)
                .filter(mission -> Objects.equals(mission.getDescription(), target.description()))
                .ifPresent(action));
    }

    private record Target(Long id, String title, String description) {
    }
}
