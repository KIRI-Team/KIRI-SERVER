package com.kiri.server.domain.image.service;

import com.kiri.server.domain.image.converter.ImageConverter;
import com.kiri.server.domain.image.dto.ImageReqDTO;
import com.kiri.server.domain.image.dto.ImageResDTO;
import com.kiri.server.domain.image.enums.ImageContentType;
import com.kiri.server.domain.image.event.ImageConfirmedEvent;
import com.kiri.server.domain.image.exception.ImageException;
import com.kiri.server.domain.image.exception.code.ImageErrorCode;
import com.kiri.server.global.s3.S3Properties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.MetadataDirective;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

@Service
@RequiredArgsConstructor
@Slf4j
public class ImageService {

    private static final String PENDING_KEY_FORMAT = "pending/user/%d/%s.%s";
    private static final String PENDING_PREFIX = "pending/user/";
    private static final String ORIGINAL_PREFIX = "user/original/";
    private static final String ADMIN_PENDING_KEY_FORMAT = "pending/admin/%d/%s.%s";
    private static final String ADMIN_PENDING_PREFIX = "pending/admin/";
    private static final String ADMIN_PUBLIC_PREFIX = "public/content/";
    private static final Pattern FILE_NAME_PATTERN = Pattern.compile("[0-9a-f-]{36}\\.(jpg|png|webp)");
    private static final String CACHE_CONTROL = "max-age=31536000, immutable";

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final S3Properties s3Properties;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;
    @Qualifier("imageConfirmExecutor")
    private final Executor imageConfirmExecutor;
    private final ImageDeleteRetryService imageDeleteRetryService;

    public ImageResDTO.PresignedUrl issuePresignedUrl(Long memberId, ImageReqDTO.PresignedUrl dto) {
        ImageContentType contentType = ImageContentType.from(dto.contentType());
        if (dto.contentLength() > s3Properties.maxUploadSize().toBytes()) {
            throw new ImageException(ImageErrorCode.IMAGE_TOO_LARGE);
        }
        return presign(PENDING_KEY_FORMAT.formatted(memberId, UUID.randomUUID(), contentType.getExtension()), dto);
    }

    // 관리자 콘텐츠 이미지(미션·장소·끼리 픽). 확정되면 서명 없이 열리는 public/ 경로로 옮긴다.
    public ImageResDTO.PresignedUrl issueAdminPresignedUrl(Long adminId, ImageReqDTO.PresignedUrl dto) {
        ImageContentType contentType = ImageContentType.from(dto.contentType());
        if (dto.contentLength() > s3Properties.maxUploadSize().toBytes()) {
            throw new ImageException(ImageErrorCode.IMAGE_TOO_LARGE);
        }
        return presign(ADMIN_PENDING_KEY_FORMAT.formatted(adminId, UUID.randomUUID(), contentType.getExtension()), dto);
    }

    // 확정된 public 이미지 키를 돌려준다.
    public String confirmAdminUpload(Long adminId, String pendingKey) {
        String prefix = ADMIN_PENDING_PREFIX + adminId + "/";
        if (pendingKey == null || !pendingKey.startsWith(prefix)
                || !FILE_NAME_PATTERN.matcher(pendingKey.substring(prefix.length())).matches()) {
            throw new ImageException(ImageErrorCode.INVALID_IMAGE_KEY);
        }
        String fileName = pendingKey.substring(prefix.length());
        HeadObjectResponse head = headObject(pendingKey);
        ImageContentType contentType = ImageContentType.from(head.contentType());
        if (head.contentLength() > s3Properties.maxUploadSize().toBytes()) {
            throw new ImageException(ImageErrorCode.IMAGE_TOO_LARGE);
        }
        String publicKey = ADMIN_PUBLIC_PREFIX + fileName;
        try {
            s3Client.copyObject(CopyObjectRequest.builder()
                    .sourceBucket(s3Properties.bucket())
                    .sourceKey(pendingKey)
                    .destinationBucket(s3Properties.bucket())
                    .destinationKey(publicKey)
                    .metadataDirective(MetadataDirective.REPLACE)
                    .contentType(contentType.getMimeType())
                    .cacheControl(CACHE_CONTROL)
                    .build());
        } catch (SdkException e) {
            throw new ImageException(ImageErrorCode.STORAGE_ERROR, e);
        }
        eventPublisher.publishEvent(new ImageConfirmedEvent(pendingKey, publicKey));
        return publicKey;
    }

    private ImageResDTO.PresignedUrl presign(String imageKey, ImageReqDTO.PresignedUrl dto) {
        PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                .bucket(s3Properties.bucket())
                .key(imageKey)
                .contentType(dto.contentType())
                .contentLength(dto.contentLength())
                .build();

        PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder()
                .signatureDuration(s3Properties.presignedUrlExpiration())
                .putObjectRequest(putObjectRequest)
                .build();

        PresignedPutObjectRequest presigned;

        try {
            presigned = s3Presigner.presignPutObject(presignRequest);
        } catch (SdkException e) {
            throw new ImageException(ImageErrorCode.STORAGE_ERROR, e);
        }

        LocalDateTime expiresAt = LocalDateTime.ofInstant(presigned.expiration(), clock.getZone());
        return ImageConverter.toPresignedUrl(presigned.url().toString(), imageKey, expiresAt);
    }

    public List<String> confirmUploads(Long memberId, List<String> pendingKeys) {
        List<String> fileNames = pendingKeys.stream()
                .map(pendingKey -> extractFileName(memberId, pendingKey))
                .toList();

        List<CompletableFuture<String>> futures = IntStream.range(0, pendingKeys.size())
                .mapToObj(i -> CompletableFuture.supplyAsync(
                        () -> copyToOriginal(memberId, pendingKeys.get(i), fileNames.get(i)), imageConfirmExecutor))
                .toList();

        List<String> originalKeys = new ArrayList<>();
        ImageException failure = null;
        for (CompletableFuture<String> future : futures) {
            try {
                originalKeys.add(future.join());
            } catch (CompletionException e) {
                if (failure == null) {
                    failure = toImageException(e.getCause());
                }
            }
        }

        if (failure != null) {
            originalKeys.forEach(this::deleteImage);
            throw failure;
        }
        return originalKeys;
    }

    private String copyToOriginal(Long memberId, String pendingKey, String fileName) {
        HeadObjectResponse head = headObject(pendingKey);

        ImageContentType contentType = ImageContentType.from(head.contentType());
        if (head.contentLength() > s3Properties.maxUploadSize().toBytes()) {
            throw new ImageException(ImageErrorCode.IMAGE_TOO_LARGE);
        }

        String extension = fileName.substring(fileName.lastIndexOf('.') + 1);
        String originalKey = ORIGINAL_PREFIX + memberId + "/" + UUID.randomUUID() + "." + extension;

        CopyObjectRequest copyRequest = CopyObjectRequest.builder()
                .sourceBucket(s3Properties.bucket())
                .sourceKey(pendingKey)
                .destinationBucket(s3Properties.bucket())
                .destinationKey(originalKey)
                .metadataDirective(MetadataDirective.REPLACE)
                .contentType(contentType.getMimeType())
                .cacheControl(CACHE_CONTROL)
                .build();

        try {
            s3Client.copyObject(copyRequest);
        } catch (SdkException e) {
            throw new ImageException(ImageErrorCode.STORAGE_ERROR, e);
        }

        return originalKey;
    }

    private ImageException toImageException(Throwable cause) {
        if (cause instanceof ImageException imageException) {
            return imageException;
        }
        return new ImageException(ImageErrorCode.STORAGE_ERROR, cause);
    }

    public void deleteImage(String key) {
        try {
            deleteObject(key);
        } catch (SdkException e) {
            log.warn("이미지 삭제 실패 key={}", key, e);
            imageDeleteRetryService.recordFailure(key, e.getMessage());
        }
    }

    public void deleteObject(String key) {
        s3Client.deleteObject(DeleteObjectRequest.builder()
                .bucket(s3Properties.bucket())
                .key(key)
                .build());
    }

    private String extractFileName(Long memberId, String pendingKey) {
        String prefix = PENDING_PREFIX + memberId + "/";
        if (pendingKey == null || !pendingKey.startsWith(prefix)) {
            throw new ImageException(ImageErrorCode.INVALID_IMAGE_KEY);
        }
        String fileName = pendingKey.substring(prefix.length());
        if (!FILE_NAME_PATTERN.matcher(fileName).matches()){
            throw new ImageException(ImageErrorCode.INVALID_IMAGE_KEY);
        }
        return fileName;
    }

    private HeadObjectResponse headObject(String key) {
        try {
            return s3Client.headObject(HeadObjectRequest.builder()
                    .bucket(s3Properties.bucket())
                    .key(key)
                    .build());
        }catch (S3Exception e) {
            if (e.statusCode()==404){
                throw new ImageException(ImageErrorCode.IMAGE_NOT_UPLOADED, e);
            }
            throw new ImageException(ImageErrorCode.STORAGE_ERROR, e);
        }catch (SdkException e){
            throw new ImageException(ImageErrorCode.STORAGE_ERROR, e);
        }
    }
}
