package com.kiri.server.domain.image.scheduler;

import com.kiri.server.domain.image.entity.ImageDeleteRetry;
import com.kiri.server.domain.image.service.ImageDeleteRetryService;
import com.kiri.server.domain.image.service.ImageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;

@Slf4j
@Component
@RequiredArgsConstructor
public class ImageDeleteRetryScheduler {

    private static final int BATCH_SIZE = 50;

    private final ImageDeleteRetryService imageDeleteRetryService;
    private final ImageService imageService;

    @Scheduled(cron = "${image.delete-retry-cron:0 */10 * * * *}", zone = "Asia/Seoul")
    public void retryFailedDeletes() {
        for (ImageDeleteRetry retry : imageDeleteRetryService.pending(BATCH_SIZE)) {
            String key = retry.getImageKey();
            try {
                imageService.deleteObject(key);
                imageDeleteRetryService.resolve(key);
            } catch (SdkException e) {
                imageDeleteRetryService.recordFailure(key, e.getMessage());
                if (retry.getAttemptCount() + 1 >= ImageDeleteRetryService.MAX_ATTEMPTS) {
                    log.error("이미지 삭제 재시도 횟수 초과 key={}", key, e);
                } else {
                    log.warn("이미지 삭제 재시도 실패 key={}", key, e);
                }
            } catch (RuntimeException e) {
                log.error("이미지 삭제 재시도 처리 실패 key={}", key, e);
            }
        }
    }
}
