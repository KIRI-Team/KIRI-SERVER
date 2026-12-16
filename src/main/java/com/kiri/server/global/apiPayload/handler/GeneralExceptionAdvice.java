package com.kiri.server.global.apiPayload.handler;

import com.kiri.server.global.apiPayload.ApiResponse;
import com.kiri.server.global.apiPayload.code.BaseErrorCode;
import com.kiri.server.global.apiPayload.code.GeneralErrorCode;
import com.kiri.server.global.apiPayload.exception.ProjectException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.TypeMismatchException;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.sql.SQLException;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Slf4j
@RestControllerAdvice
public class GeneralExceptionAdvice extends ResponseEntityExceptionHandler {

    private static final String GLOBAL_ERROR_KEY = "global";
    private static final String INVALID_FORMAT_MESSAGE = "올바르지 않은 형식입니다.";
    private static final String INVALID_BODY_MESSAGE = "요청 Body 형식이 잘못되었습니다.";
    private static final String TYPE_MISMATCH_CODE = "typeMismatch";

    // 같은 필드에 에러가 여러 개일 때 남길 메시지 우선순위 (낮을수록 우선)
    private static final Set<String> REQUIRED_CONSTRAINTS = Set.of("NotNull", "NotBlank", "NotEmpty");
    private static final Set<String> RANGE_CONSTRAINTS = Set.of(
            "Size", "Min", "Max", "DecimalMin", "DecimalMax", "Digits",
            "Positive", "PositiveOrZero", "Negative", "NegativeOrZero");
    private static final int REQUIRED_PRIORITY = 0;
    private static final int BINDING_FAILURE_PRIORITY = 1;
    private static final int RANGE_PRIORITY = 2;
    private static final int OTHER_PRIORITY = 3;

    // 프로젝트에서 발생한 에러
    @ExceptionHandler(ProjectException.class)
    public ResponseEntity<ApiResponse<Void>> handleProjectException(ProjectException ex) {
        BaseErrorCode errorCode = ex.getErrorCode();
        if (ex.getCause() == null) {
            log.warn("[{}] {}: {}", ex.getClass().getSimpleName(), errorCode.getCode(), errorCode.getMessage());
        } else if (errorCode.getHttpStatus().is4xxClientError()) {
            log.warn("[{}] {}: {} (cause={})", ex.getClass().getSimpleName(), errorCode.getCode(), errorCode.getMessage(), causeDetail(ex.getCause()));
        } else {
            log.error("[{}] {}: {}", ex.getClass().getSimpleName(), errorCode.getCode(), errorCode.getMessage(), ex);
        }

        return ResponseEntity.status(errorCode.getHttpStatus())
                .body(ApiResponse.onFailure(errorCode));
    }

    // @Validated 경로/쿼리 파라미터 검증
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Object> handleConstraintViolationException(ConstraintViolationException ex) {
        log.warn("[ConstraintViolationException] 경로/쿼리 파라미터 검증 실패: {}", ex.getMessage());
        FieldErrorCollector errors = new FieldErrorCollector();
        ex.getConstraintViolations().forEach(violation -> {
            String path = violation.getPropertyPath().toString();
            String field = path.substring(path.lastIndexOf('.') + 1);
            errors.add(field, constraintName(violation), violation.getMessage());
        });

        BaseErrorCode errorCode = GeneralErrorCode.BAD_REQUEST;
        return ResponseEntity.status(errorCode.getHttpStatus())
                .body(ApiResponse.onFailure(errorCode, errors.toResult()));

    }

    // 유니크 제약
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Object> handleDataIntegrityViolationException(DataIntegrityViolationException ex) {
        BaseErrorCode errorCode = GeneralErrorCode.CONFLICT;
        String detail = ex.getCause() != null ? causeDetail(ex.getCause()) : "원인 없음";
        log.warn("[DataIntegrityViolationException] {}: {}", errorCode.getCode(), detail);

        return ResponseEntity.status(errorCode.getHttpStatus())
                .body(ApiResponse.onFailure(errorCode));
    }

    // 서버 내부 에러
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleUnexpectedException(Exception ex) {
        log.error("[UnexpectedException] 서버 내부 에러: ", ex);

        BaseErrorCode errorCode = GeneralErrorCode.INTERNAL_SERVER_ERROR;
        return ResponseEntity.status(errorCode.getHttpStatus())
                .body(ApiResponse.onFailure(errorCode));

    }

    // 오버라이드
    // @Valid(DTO 검증 실패)
    @Override
    protected @Nullable ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        log.warn("[MethodArgumentNotValidException] @Valid 검증 실패: {}", ex.getMessage());
        FieldErrorCollector errors = new FieldErrorCollector();
        ex.getBindingResult().getFieldErrors().forEach(errors::add);
        ex.getBindingResult().getGlobalErrors().forEach(errors::addGlobal);

        BaseErrorCode errorCode = GeneralErrorCode.BAD_REQUEST;
        return ResponseEntity.status(errorCode.getHttpStatus())
                .headers(headers)
                .body(ApiResponse.onFailure(errorCode, errors.toResult()));
    }

    // JSON 파싱 실패
    @Override
    protected @Nullable ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Throwable cause = ex.getCause();
        log.warn("[HttpMessageNotReadableException] JSON 파싱 실패: cause={}", cause != null ? cause.getClass().getSimpleName() : "unknown");

        BaseErrorCode errorCode = GeneralErrorCode.BAD_REQUEST;
        return ResponseEntity.status(errorCode.getHttpStatus())
                .headers(headers)
                .body(ApiResponse.onFailure(errorCode, Map.of(GLOBAL_ERROR_KEY, INVALID_BODY_MESSAGE)));
    }

    // 쿼리 파라미터 누락
    @Override
    protected @Nullable ResponseEntity<Object> handleMissingServletRequestParameter(
            MissingServletRequestParameterException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        log.warn("[MissingServletRequestParameterException] 필수 파라미터 누락: {}", ex.getMessage());

        BaseErrorCode errorCode = GeneralErrorCode.BAD_REQUEST;
        return ResponseEntity.status(errorCode.getHttpStatus())
                .headers(headers)
                .body(ApiResponse.onFailure(errorCode));
    }

    // 잘못된 Content-Type
    @Override
    protected @Nullable ResponseEntity<Object> handleHttpMediaTypeNotSupported(
            HttpMediaTypeNotSupportedException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        log.warn("[HttpMediaTypeNotSupportedException] 지원하지 않는 Content-Type: {}", ex.getMessage());

        BaseErrorCode errorCode = GeneralErrorCode.UNSUPPORTED_MEDIA_TYPE;
        return ResponseEntity.status(errorCode.getHttpStatus())
                .headers(headers)
                .body(ApiResponse.onFailure(errorCode));
    }

    // 잘못된 Http 메소드
    @Override
    protected @Nullable ResponseEntity<Object> handleHttpRequestMethodNotSupported(
            HttpRequestMethodNotSupportedException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        log.warn("[HttpRequestMethodNotSupportedException] 지원하지 않는 HTTP Method: {}", ex.getMessage());

        BaseErrorCode errorCode = GeneralErrorCode.METHOD_NOT_ALLOWED;
        return ResponseEntity.status(errorCode.getHttpStatus())
                .headers(headers)
                .body(ApiResponse.onFailure(errorCode));
    }

    // 타입 불일치
    @Override
    protected @Nullable ResponseEntity<Object> handleTypeMismatch(
            TypeMismatchException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (ex instanceof MethodArgumentTypeMismatchException matEx) {
            Object value = matEx.getValue();
            String valueType = value != null ? value.getClass().getSimpleName() : "null";
            log.warn("[MethodArgumentTypeMismatchException] 타입 불일치: parameter={}, valueType={}", matEx.getName(), valueType);
        } else {
            log.warn("[TypeMismatchException] 타입 불일치: property={}", ex.getPropertyName());
        }

        BaseErrorCode errorCode = GeneralErrorCode.BAD_REQUEST;
        return ResponseEntity.status(errorCode.getHttpStatus())
                .headers(headers)
                .body(ApiResponse.onFailure(errorCode));
    }

    // 존재하지 않는 엔드포인트
    @Override
    protected @Nullable ResponseEntity<Object> handleNoResourceFoundException(
            NoResourceFoundException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        log.warn("[NoResourceFoundException] 존재하지 않는 엔드포인트: {}", ex.getMessage());

        BaseErrorCode errorCode = GeneralErrorCode.NOT_FOUND;
        return ResponseEntity.status(errorCode.getHttpStatus())
                .headers(headers)
                .body(ApiResponse.onFailure(errorCode));
    }

    // 컨트롤러 파라미터 검증 (클래스 레벨 @Validated 없을 때 스프링 기본 메소드 검증)
    @Override
    protected @Nullable ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {

        // 반환값 검증 실패
        if (ex.isForReturnValue()) {
            log.error("[HandlerMethodValidationException] 컨트롤러 반환값 검증 실패: {}", ex.getMessage(), ex);
            BaseErrorCode errorCode = GeneralErrorCode.INTERNAL_SERVER_ERROR;
            return ResponseEntity.status(errorCode.getHttpStatus())
                    .headers(headers)
                    .body(ApiResponse.onFailure(errorCode));
        }

        // 입력값 검증 실패
        log.warn("[HandlerMethodValidationException] 컨트롤러 파라미터 검증 실패: {}", ex.getMessage());
        FieldErrorCollector errors = new FieldErrorCollector();
        ex.getParameterValidationResults().forEach(result -> {
            if (result instanceof ParameterErrors parameterErrors) {
                parameterErrors.getFieldErrors().forEach(errors::add);
                parameterErrors.getGlobalErrors().forEach(errors::addGlobal);
            } else {
                String parameterName = result.getMethodParameter().getParameterName();
                result.getResolvableErrors().forEach(error ->
                        errors.add(parameterName, lastCode(error), error.getDefaultMessage()));
            }
        });

        BaseErrorCode errorCode = GeneralErrorCode.BAD_REQUEST;
        return ResponseEntity.status(errorCode.getHttpStatus())
                .headers(headers)
                .body(ApiResponse.onFailure(errorCode, errors.toResult()));
    }

    // 오버라이드 되지 않은 나머지 ResponseEntityExceptionHandler 예외
    @Override
    protected @Nullable ResponseEntity<Object> handleExceptionInternal(
            Exception ex, @Nullable Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        if (statusCode.is4xxClientError()) {
            log.warn("[{}] {}", ex.getClass().getSimpleName(), statusCode);
        } else {
            log.error("[{}] {} - {}", ex.getClass().getSimpleName(), statusCode, ex.getMessage(), ex);
        }

        ApiResponse<Void> response = new ApiResponse<>(
                false,
                "UNHANDLED_" + ex.getClass().getSimpleName(),
                "요청을 처리할 수 없습니다.",
                null
        );

        return super.handleExceptionInternal(ex, response, headers, statusCode, request);
    }

    // 제약 애노테이션 이름 (NotBlank, Min 등)
    private static String constraintName(ConstraintViolation<?> violation) {
        return violation.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName();
    }

    // 에러 코드 목록 중 가장 일반적인 코드 (Min.page, Min.java.lang.Integer, Min 중 Min)
    private static @Nullable String lastCode(MessageSourceResolvable error) {
        String[] codes = error.getCodes();
        return (codes == null || codes.length == 0) ? null : codes[codes.length - 1];
    }

    private static int priority(@Nullable String code) {
        if (code != null && REQUIRED_CONSTRAINTS.contains(code)) {
            return REQUIRED_PRIORITY;
        }
        if (TYPE_MISMATCH_CODE.equals(code)) {
            return BINDING_FAILURE_PRIORITY;
        }
        if (code != null && RANGE_CONSTRAINTS.contains(code)) {
            return RANGE_PRIORITY;
        }
        return OTHER_PRIORITY;
    }

    // 키(필드)마다 메시지 하나만 결정적으로 고른다
    // 우선순위 → 코드 이름 → 메시지 순으로 비교해 입력 순서(검증기 Set 순회 순서)와 무관하게 같은 결과를 낸다
    private static final class FieldErrorCollector {

        private record Candidate(int priority, @Nullable String code, @Nullable String message) {
        }

        private static final Comparator<Candidate> ORDER = Comparator
                .comparingInt(Candidate::priority)
                .thenComparing(Candidate::code, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Candidate::message, Comparator.nullsLast(Comparator.naturalOrder()));

        private final Map<String, Candidate> selected = new LinkedHashMap<>();

        void add(FieldError error) {
            // 타입 변환 실패 등 바인딩 실패는 Spring 기본 메시지에 Java 타입명이 들어가므로 고정 문구로 바꾼다
            if (error.isBindingFailure()) {
                put(error.getField(), new Candidate(BINDING_FAILURE_PRIORITY, error.getCode(), INVALID_FORMAT_MESSAGE));
                return;
            }
            add(error.getField(), error.getCode(), error.getDefaultMessage());
        }

        void addGlobal(ObjectError error) {
            add(GLOBAL_ERROR_KEY, error.getCode(), error.getDefaultMessage());
        }

        void add(String key, @Nullable String code, @Nullable String message) {
            if (TYPE_MISMATCH_CODE.equals(code)) {
                message = INVALID_FORMAT_MESSAGE;
            }
            put(key, new Candidate(priority(code), code, message));
        }

        private void put(String key, Candidate candidate) {
            selected.merge(key, candidate, (current, next) -> ORDER.compare(next, current) < 0 ? next : current);
        }

        Map<String, String> toResult() {
            Map<String, String> result = new LinkedHashMap<>();
            selected.forEach((key, candidate) -> result.put(key, candidate.message()));
            return result;
        }
    }

    // DB 상세정보 노출 없이 원인 예외가 어떤 종류인지만
    private static String causeDetail(Throwable cause) {
        Throwable root = NestedExceptionUtils.getMostSpecificCause(cause);
        if (root instanceof SQLException sqlEx) {
            return "sqlState=%s, vendorCode=%d".formatted(sqlEx.getSQLState(), sqlEx.getErrorCode());
        }
        return root.getClass().getSimpleName();
    }

}
