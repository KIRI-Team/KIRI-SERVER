package com.kiri.server.domain.review.servide;

import com.kiri.server.domain.bucket.entity.BucketItem;
import com.kiri.server.domain.bucket.enums.BucketStatus;
import com.kiri.server.domain.image.event.ImageConfirmedEvent;
import com.kiri.server.domain.image.event.ImageDeletedEvent;
import com.kiri.server.domain.image.exception.ImageException;
import com.kiri.server.domain.image.exception.code.ImageErrorCode;
import com.kiri.server.domain.image.service.ImageService;
import com.kiri.server.domain.family.entity.Family;
import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.member.exception.MemberException;
import com.kiri.server.domain.member.exception.code.MemberErrorCode;
import com.kiri.server.domain.member.repository.MemberRepository;
import com.kiri.server.domain.mission.repository.FamilyMissionRecommendationRepository;
import com.kiri.server.domain.notification.service.NotificationService;
import com.kiri.server.domain.review.converter.ReviewConverter;
import com.kiri.server.domain.review.converter.ReviewPhotoConverter;
import com.kiri.server.domain.review.dto.ReviewReqDTO;
import com.kiri.server.domain.review.dto.ReviewResDTO;
import com.kiri.server.domain.review.entity.Review;
import com.kiri.server.domain.review.entity.ReviewPhoto;
import com.kiri.server.domain.review.exception.ReviewException;
import com.kiri.server.domain.review.exception.code.ReviewErrorCode;
import com.kiri.server.domain.review.repository.ReviewPhotoRepository;
import com.kiri.server.domain.review.repository.ReviewRepository;
import com.kiri.server.domain.schedule.entity.Schedule;
import com.kiri.server.domain.schedule.entity.ScheduleParticipant;
import com.kiri.server.domain.schedule.enums.ScheduleStatus;
import com.kiri.server.domain.schedule.exception.ScheduleException;
import com.kiri.server.domain.schedule.exception.code.ScheduleErrorCode;
import com.kiri.server.domain.schedule.repository.ScheduleParticipantRepository;
import com.kiri.server.domain.schedule.repository.ScheduleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ReviewService {

    private final ReviewRepository reviewRepository;
    private final ReviewPhotoRepository reviewPhotoRepository;
    private final ScheduleRepository scheduleRepository;
    private final ScheduleParticipantRepository scheduleParticipantRepository;
    private final ImageService imageService;
    private final FamilyMissionRecommendationRepository familyMissionRecommendationRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final MemberRepository memberRepository;
    private final NotificationService notificationService;
    private final TransactionTemplate transactionTemplate;

    public ReviewResDTO.Create createReview(Long memberId, Long scheduleId, ReviewReqDTO.Create dto) {
        validateNoDuplicateImageKeys(dto.imageKeys());

        transactionTemplate.execute(status -> loadReviewTarget(memberId, scheduleId, false));

        List<String> confirmedKeys = imageService.confirmUploads(memberId, dto.imageKeys());

        AtomicBoolean transactionStarted = new AtomicBoolean(false);
        try {
            return transactionTemplate.execute(status -> {
                publishImageConfirmed(dto.imageKeys(), confirmedKeys);
                transactionStarted.set(true);
                return saveReview(memberId, scheduleId, dto, confirmedKeys);
            });
        } catch (RuntimeException e) {
            if (!transactionStarted.get()) {
                publishImageDeleted(confirmedKeys);
            }
            throw e;
        }
    }

    private ReviewResDTO.Create saveReview(Long memberId, Long scheduleId, ReviewReqDTO.Create dto, List<String> confirmedKeys) {
        ReviewTarget target = loadReviewTarget(memberId, scheduleId, true);
        Schedule schedule = target.schedule();
        ScheduleParticipant scheduleParticipant = target.scheduleParticipant();

        Review review = ReviewConverter.toReview(schedule, scheduleParticipant, dto);

        reviewRepository.save(review);

        for (int i = 0; i < confirmedKeys.size(); i++) {
            ReviewPhoto reviewPhoto = ReviewPhotoConverter.toReviewPhoto(review, confirmedKeys.get(i), i + 1);
            reviewPhotoRepository.save(reviewPhoto);
        }

        LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Seoul"));

        if (schedule.getStatus() != ScheduleStatus.COMPLETED) {
            schedule.complete(now);
        }

        BucketItem bucketItem = schedule.getBucketItem();

        if (bucketItem != null) {
            if (bucketItem.getStatus() != BucketStatus.COMPLETED) {
                bucketItem.markCompleted(now);
            }

            familyMissionRecommendationRepository
                    .findFirstByFamilyIdAndStartedAtLessThanEqualAndEndedAtGreaterThanOrderByStartedAtDesc(bucketItem.getFamily().getId(), now, now)
                    .filter(recommendation -> recommendation.getCompletedAt() == null && recommendation.getMission().getId().equals(bucketItem.getMission().getId()))
                    .ifPresent(recommendation -> {
                        recommendation.markCompleted(now);
                        notificationService.createWeeklyMissionCompletedNotifications(recommendation, scheduleParticipant.getMember());
                    });
        }

        notificationService.createReviewCreatedNotifications(schedule, scheduleParticipant);

        return ReviewConverter.toCreateResponse(review);
    }

    private ReviewTarget loadReviewTarget(Long memberId, Long scheduleId, boolean forUpdate) {
        Schedule schedule = (forUpdate ? scheduleRepository.findByIdForUpdate(scheduleId) : scheduleRepository.findById(scheduleId))
                .orElseThrow(() -> new ScheduleException(ScheduleErrorCode.SCHEDULE_NOT_FOUND));

        if (schedule.getStatus() == ScheduleStatus.CANCELLED || schedule.getStatus() == ScheduleStatus.NOT_CONFIRMED) {
            throw new ReviewException(ReviewErrorCode.INVALID_SCHEDULE_STATE);
        }

        ScheduleParticipant scheduleParticipant = (forUpdate
                ? scheduleParticipantRepository.findBySchedule_IdAndMember_IdForUpdate(scheduleId, memberId)
                : scheduleParticipantRepository.findBySchedule_IdAndMember_Id(scheduleId, memberId))
                .orElseThrow(() -> new ReviewException(ReviewErrorCode.NOT_PARTICIPANT));

        if (reviewRepository.existsBySchedule_IdAndScheduleParticipant_Id(
                scheduleId,
                scheduleParticipant.getId()
        )) {
            throw new ReviewException(ReviewErrorCode.DUPLICATE_REVIEW);
        }

        return new ReviewTarget(schedule, scheduleParticipant);
    }

    private record ReviewTarget(Schedule schedule, ScheduleParticipant scheduleParticipant) {
    }

    public ReviewResDTO.Create updateReview(Long memberId, Long scheduleId, Long reviewId, ReviewReqDTO.Create dto) {
        validateNoDuplicateImageKeys(dto.imageKeys());

        List<String> newKeys = transactionTemplate.execute(status -> {
            Review review = getOwnReview(memberId, scheduleId, reviewId);
            Set<String> existingKeys = reviewPhotoRepository.findByReview_Id(review.getId()).stream()
                    .map(ReviewPhoto::getImageKey)
                    .collect(Collectors.toSet());
            return dto.imageKeys().stream()
                    .filter(key -> !existingKeys.contains(key))
                    .toList();
        });

        List<String> confirmedKeys = imageService.confirmUploads(memberId, newKeys);
        Map<String, String> confirmedByPending = new HashMap<>();
        for (int i = 0; i < newKeys.size(); i++) {
            confirmedByPending.put(newKeys.get(i), confirmedKeys.get(i));
        }

        AtomicBoolean transactionStarted = new AtomicBoolean(false);
        try {
            return transactionTemplate.execute(status -> {
                publishImageConfirmed(newKeys, confirmedKeys);
                transactionStarted.set(true);
                Review review = getOwnReview(memberId, scheduleId, reviewId);
                review.update(dto.content(), dto.starRating(), dto.isRejoinIntended());
                replacePhotos(review, dto.imageKeys(), confirmedByPending);
                return ReviewConverter.toCreateResponse(review);
            });
        } catch (RuntimeException e) {
            if (!transactionStarted.get()) {
                publishImageDeleted(confirmedKeys);
            }
            throw e;
        }
    }

    @Transactional
    public void deleteReview(Long memberId, Long scheduleId, Long reviewId) {
        Review review = getOwnReview(memberId, scheduleId, reviewId);

        List<ReviewPhoto> photos = reviewPhotoRepository.findByReview_Id(review.getId());
        List<String> imageKeys = photos.stream()
                .map(ReviewPhoto::getImageKey)
                .toList();

        review.getSchedule().clearRepresentativePhotoIfIn(photos.stream().map(ReviewPhoto::getId).toList());
        reviewPhotoRepository.deleteAll(photos);
        reviewRepository.delete(review);

        if (!imageKeys.isEmpty()) {
            eventPublisher.publishEvent(new ImageDeletedEvent(imageKeys));
        }
    }

    @Transactional
    public ReviewResDTO.RepresentativePhoto changeRepresentativePhoto(Long memberId, Long scheduleId, Long reviewPhotoId) {
        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new MemberException(MemberErrorCode.NOT_FOUND));
        Family family = member.getFamily();
        if (family == null) {
            throw new ReviewException(ReviewErrorCode.FORBIDDEN_FAMILY);
        }

        Schedule schedule = scheduleRepository.findById(scheduleId)
                .orElseThrow(() -> new ScheduleException(ScheduleErrorCode.SCHEDULE_NOT_FOUND));
        if (schedule.getFamily() == null || !schedule.getFamily().getId().equals(family.getId())) {
            throw new ReviewException(ReviewErrorCode.FORBIDDEN_FAMILY);
        }

        ReviewPhoto photo = reviewPhotoRepository.findByIdAndScheduleId(reviewPhotoId, scheduleId)
                .orElseThrow(() -> new ReviewException(ReviewErrorCode.REVIEW_PHOTO_NOT_FOUND));

        schedule.changeRepresentativePhoto(photo.getId());

        return ReviewConverter.toRepresentativePhotoResponse(scheduleId, photo.getId());
    }

    private Review getOwnReview(Long memberId, Long scheduleId, Long reviewId) {
        Review review = reviewRepository.findByIdAndScheduleIdWithWriter(reviewId, scheduleId)
                .orElseThrow(() -> new ReviewException(ReviewErrorCode.REVIEW_NOT_FOUND));

        Member writer = review.getScheduleParticipant().getMember();
        if (writer != null && writer.getId().equals(memberId)) {
            return review;
        }

        // 작성자가 아닐 때 요청자 가족을 조회해 다른 가족 / 같은 가족 비작성자 구분
        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new MemberException(MemberErrorCode.NOT_FOUND));
        Family family = member.getFamily();
        Family scheduleFamily = review.getSchedule().getFamily();
        if (family == null || scheduleFamily == null || !scheduleFamily.getId().equals(family.getId())) {
            throw new ReviewException(ReviewErrorCode.FORBIDDEN_FAMILY);
        }
        throw new ReviewException(ReviewErrorCode.NOT_REVIEW_WRITER);
    }

    // 이미지 키 중복 거부
    private void validateNoDuplicateImageKeys(List<String> imageKeys) {
        if (new HashSet<>(imageKeys).size() != imageKeys.size()) {
            throw new ImageException(ImageErrorCode.INVALID_IMAGE_KEY);
        }
    }

    // 기존 사진은 행을 유지한 채 순서만 갱신 / 새 키만 업로드 확정 / 빠진 사진은 행 삭제 후 커밋 후 S3에서 지움
    private void replacePhotos(Review review, List<String> imageKeys, Map<String, String> confirmedByPending) {
        Map<String, ReviewPhoto> existingByKey = reviewPhotoRepository.findByReview_Id(review.getId()).stream()
                .collect(Collectors.toMap(ReviewPhoto::getImageKey, Function.identity()));
        Set<String> requestedKeys = new HashSet<>(imageKeys);

        List<ReviewPhoto> removedPhotos = existingByKey.values().stream()
                .filter(photo -> !requestedKeys.contains(photo.getImageKey()))
                .toList();
        review.getSchedule().clearRepresentativePhotoIfIn(removedPhotos.stream().map(ReviewPhoto::getId).toList());
        reviewPhotoRepository.deleteAll(removedPhotos);

        for (int i = 0; i < imageKeys.size(); i++) {
            String key = imageKeys.get(i);
            ReviewPhoto existing = existingByKey.get(key);
            if (existing != null) {
                existing.changeDisplayOrder(i + 1);
            } else {
                String confirmedKey = confirmedByPending.get(key);
                if (confirmedKey == null) {
                    throw new ImageException(ImageErrorCode.INVALID_IMAGE_KEY);
                }
                reviewPhotoRepository.save(ReviewPhotoConverter.toReviewPhoto(review, confirmedKey, i + 1));
            }
        }

        if (!removedPhotos.isEmpty()) {
            List<String> removedKeys = removedPhotos.stream().map(ReviewPhoto::getImageKey).toList();
            eventPublisher.publishEvent(new ImageDeletedEvent(removedKeys));
        }
    }

    private void publishImageConfirmed(List<String> pendingKeys, List<String> confirmedKeys) {
        for (int i = 0; i < pendingKeys.size(); i++) {
            eventPublisher.publishEvent(new ImageConfirmedEvent(pendingKeys.get(i), confirmedKeys.get(i)));
        }
    }

    private void publishImageDeleted(List<String> imageKeys) {
        if (!imageKeys.isEmpty()) {
            eventPublisher.publishEvent(new ImageDeletedEvent(imageKeys));
        }
    }
}
