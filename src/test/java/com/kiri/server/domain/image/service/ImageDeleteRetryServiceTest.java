package com.kiri.server.domain.image.service;

import com.kiri.server.domain.image.entity.ImageDeleteRetry;
import com.kiri.server.domain.image.repository.ImageDeleteRetryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ImageDeleteRetryServiceTest {

    private static final String KEY = "user/original/1/3f2b8c1e-7d4a-4f6b-9a2e-1c5d8e9f0a7b.jpg";

    @Mock
    private ImageDeleteRetryRepository imageDeleteRetryRepository;

    @Mock
    private PlatformTransactionManager transactionManager;

    private ImageDeleteRetryService imageDeleteRetryService;

    @BeforeEach
    void setUp() {
        imageDeleteRetryService = new ImageDeleteRetryService(imageDeleteRetryRepository, transactionManager);
    }

    @Test
    @DisplayName("처음 실패한 키는 시도 1회로 새로 기록한다.")
    void recordFailureNew() {
        given(imageDeleteRetryRepository.findByImageKey(KEY)).willReturn(Optional.empty());
        given(imageDeleteRetryRepository.save(any(ImageDeleteRetry.class))).willAnswer(invocation -> invocation.getArgument(0));

        imageDeleteRetryService.recordFailure(KEY, "연결 실패");

        ArgumentCaptor<ImageDeleteRetry> captor = ArgumentCaptor.forClass(ImageDeleteRetry.class);
        verify(imageDeleteRetryRepository).save(captor.capture());
        assertThat(captor.getValue().getImageKey()).isEqualTo(KEY);
        assertThat(captor.getValue().getAttemptCount()).isEqualTo(1);
        assertThat(captor.getValue().getLastError()).isEqualTo("연결 실패");
    }

    @Test
    @DisplayName("이미 기록된 키는 시도 횟수를 늘리고 마지막 오류를 갱신한다.")
    void recordFailureExisting() {
        ImageDeleteRetry retry = ImageDeleteRetry.builder().imageKey(KEY).attemptCount(2).lastError("이전 오류").build();
        given(imageDeleteRetryRepository.findByImageKey(KEY)).willReturn(Optional.of(retry));

        imageDeleteRetryService.recordFailure(KEY, "x".repeat(600));

        assertThat(retry.getAttemptCount()).isEqualTo(3);
        assertThat(retry.getLastError()).hasSize(500);
        verify(imageDeleteRetryRepository, never()).save(any());
    }

    @Test
    @DisplayName("실패 기록은 호출한 쪽 트랜잭션과 분리된 새 트랜잭션에서 한다.")
    void recordFailureRequiresNew() {
        given(imageDeleteRetryRepository.findByImageKey(KEY)).willReturn(Optional.of(ImageDeleteRetry.builder().imageKey(KEY).build()));

        imageDeleteRetryService.recordFailure(KEY, "연결 실패");

        ArgumentCaptor<TransactionDefinition> captor = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(transactionManager).getTransaction(captor.capture());
        assertThat(captor.getValue().getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Test
    @DisplayName("실패 기록 중 오류가 나도 예외를 던지지 않는다.")
    void recordFailureSwallowsException() {
        given(imageDeleteRetryRepository.findByImageKey(KEY)).willThrow(new IllegalStateException("DB 오류"));

        assertThatCode(() -> imageDeleteRetryService.recordFailure(KEY, "연결 실패")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("최대 시도 횟수 미만인 건만 요청한 개수만큼 조회한다.")
    void pending() {
        List<ImageDeleteRetry> rows = List.of(ImageDeleteRetry.builder().imageKey(KEY).attemptCount(1).build());
        given(imageDeleteRetryRepository.findByAttemptCountLessThanOrderByIdAsc(ImageDeleteRetryService.MAX_ATTEMPTS, Limit.of(50)))
                .willReturn(rows);

        assertThat(imageDeleteRetryService.pending(50)).isEqualTo(rows);
    }

    @Test
    @DisplayName("삭제에 성공한 키는 재시도 기록을 지운다.")
    void resolve() {
        ImageDeleteRetry retry = ImageDeleteRetry.builder().imageKey(KEY).attemptCount(1).build();
        given(imageDeleteRetryRepository.findByImageKey(KEY)).willReturn(Optional.of(retry));

        imageDeleteRetryService.resolve(KEY);

        verify(imageDeleteRetryRepository).delete(retry);
    }

    @Test
    @DisplayName("기록이 없는 키를 정리해도 아무것도 지우지 않는다.")
    void resolveMissing() {
        given(imageDeleteRetryRepository.findByImageKey(KEY)).willReturn(Optional.empty());

        imageDeleteRetryService.resolve(KEY);

        verify(imageDeleteRetryRepository, never()).delete(any());
    }
}
