package com.kiri.server.domain.mission.scheduler;

import com.kiri.server.domain.mission.service.MissionSummaryService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MissionSummaryScheduler {

    private final MissionSummaryService missionSummaryService;

    @Async
    @Scheduled(cron = "${mission.summary-cron:0 */10 * * * *}", zone = "Asia/Seoul")
    public void summarize() {
        missionSummaryService.summarizePending();
    }
}
