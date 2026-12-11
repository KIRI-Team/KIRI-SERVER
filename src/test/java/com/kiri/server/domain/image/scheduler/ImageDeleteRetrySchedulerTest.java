package com.kiri.server.domain.image.scheduler;

import com.kiri.server.domain.image.entity.ImageDeleteRetry;
import com.kiri.server.domain.image.service.ImageDeleteRetryService;
import com.kiri.server.domain.image.service.ImageService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import software.amazon.awssdk.core.exception.SdkClientException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class ImageDeleteRetrySchedulerTest {

    private static final String KEY_1 = "user/original/1/3f2b8c1e-7d4a-4f6b-9a2e-1c5d8e9f0a7b.jpg";
    private static final String KEY_2 = "pending/user/1/3f2b8c1e-7d4a-4f6b-9a2e-1c5d8e9f0a7b.jpg";

    @Mock
    private ImageDeleteRetryService imageDeleteRetryService;

    @Mock
    private ImageService imageService;

    @InjectMocks
    private ImageDeleteRetryScheduler scheduler;

    @Test
    @DisplayName("삭제에 성공한 키는 재시도 기록을 정리한다.")
    void retrySuccess() {
        given(imageDeleteRetryService.pending(anyInt())).willReturn(List.of(retry(KEY_1, 1), retry(KEY_2, 2)));

        scheduler.retryFailedDeletes();

        verify(imageService).deleteObject(KEY_1);
        verify(imageService).deleteObject(KEY_2);
        verify(imageDeleteRetryService).resolve(KEY_1);
        verify(imageDeleteRetryService).resolve(KEY_2);
        verify(imageDeleteRetryService, never()).recordFailure(anyString(), anyString());
    }

    @Test
    @DisplayName("삭제에 실패하면 시도 횟수를 늘리고 다음 건을 계속 처리한다.")
    void retryFailure(CapturedOutput output) {
        given(imageDeleteRetryService.pending(anyInt())).willReturn(List.of(retry(KEY_1, 1), retry(KEY_2, 1)));
        willThrow(SdkClientException.create("연결 실패")).given(imageService).deleteObject(KEY_1);

        scheduler.retryFailedDeletes();

        verify(imageDeleteRetryService).recordFailure(KEY_1, "연결 실패");
        verify(imageDeleteRetryService, never()).resolve(KEY_1);
        verify(imageDeleteRetryService).resolve(KEY_2);
        assertThat(output).contains("이미지 삭제 재시도 실패 key=" + KEY_1);
        assertThat(output).doesNotContain("이미지 삭제 재시도 횟수 초과");
    }

    @Test
    @DisplayName("마지막 시도까지 실패하면 횟수 초과를 에러 로그로 남긴다.")
    void retryExhausted(CapturedOutput output) {
        given(imageDeleteRetryService.pending(anyInt()))
                .willReturn(List.of(retry(KEY_1, ImageDeleteRetryService.MAX_ATTEMPTS - 1)));
        willThrow(SdkClientException.create("연결 실패")).given(imageService).deleteObject(KEY_1);

        scheduler.retryFailedDeletes();

        verify(imageDeleteRetryService).recordFailure(KEY_1, "연결 실패");
        verify(imageDeleteRetryService, never()).resolve(KEY_1);
        assertThat(output).contains("이미지 삭제 재시도 횟수 초과 key=" + KEY_1);
    }

    @Test
    @DisplayName("정리 중 오류가 나도 다음 건을 계속 처리한다.")
    void resolveFailure() {
        given(imageDeleteRetryService.pending(anyInt())).willReturn(List.of(retry(KEY_1, 1), retry(KEY_2, 1)));
        willThrow(new IllegalStateException("DB 오류")).given(imageDeleteRetryService).resolve(KEY_1);

        scheduler.retryFailedDeletes();

        verify(imageService).deleteObject(KEY_2);
        verify(imageDeleteRetryService).resolve(KEY_2);
    }

    private ImageDeleteRetry retry(String key, int attemptCount) {
        return ImageDeleteRetry.builder().imageKey(key).attemptCount(attemptCount).build();
    }
}
