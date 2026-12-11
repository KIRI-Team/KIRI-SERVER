package com.kiri.server.domain.image.service;

import com.kiri.server.domain.image.entity.ImageDeleteRetry;
import com.kiri.server.domain.image.repository.ImageDeleteRetryRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

@Slf4j
@Service
public class ImageDeleteRetryService {

    public static final int MAX_ATTEMPTS = 5;

    private final ImageDeleteRetryRepository imageDeleteRetryRepository;
    private final TransactionTemplate requiresNewTemplate;

    public ImageDeleteRetryService(ImageDeleteRetryRepository imageDeleteRetryRepository,
                                   PlatformTransactionManager transactionManager) {
        this.imageDeleteRetryRepository = imageDeleteRetryRepository;
        this.requiresNewTemplate = new TransactionTemplate(transactionManager);
        this.requiresNewTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional(readOnly = true)
    public List<ImageDeleteRetry> pending(int limit) {
        return imageDeleteRetryRepository.findByAttemptCountLessThanOrderByIdAsc(MAX_ATTEMPTS, Limit.of(limit));
    }

    public void recordFailure(String imageKey, String error) {
        try {
            requiresNewTemplate.executeWithoutResult(status -> imageDeleteRetryRepository.findByImageKey(imageKey)
                    .orElseGet(() -> imageDeleteRetryRepository.save(ImageDeleteRetry.builder()
                            .imageKey(imageKey)
                            .build()))
                    .recordFailure(error));
        } catch (RuntimeException e) {
            log.error("이미지 삭제 실패 기록 실패 key={}", imageKey, e);
        }
    }

    @Transactional
    public void resolve(String imageKey) {
        imageDeleteRetryRepository.findByImageKey(imageKey)
                .ifPresent(imageDeleteRetryRepository::delete);
    }
}
