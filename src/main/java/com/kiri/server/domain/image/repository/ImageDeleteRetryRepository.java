package com.kiri.server.domain.image.repository;

import com.kiri.server.domain.image.entity.ImageDeleteRetry;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ImageDeleteRetryRepository extends JpaRepository<ImageDeleteRetry, Long> {

    Optional<ImageDeleteRetry> findByImageKey(String imageKey);

    List<ImageDeleteRetry> findByAttemptCountLessThanOrderByIdAsc(int maxAttempts, Limit limit);
}
