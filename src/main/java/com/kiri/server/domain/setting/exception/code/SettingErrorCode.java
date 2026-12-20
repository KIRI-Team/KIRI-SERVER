package com.kiri.server.domain.setting.exception.code;

import com.kiri.server.global.apiPayload.code.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum SettingErrorCode implements BaseErrorCode {

    // 400 Bad Request
    INVALID_REMINDER_TIME(HttpStatus.BAD_REQUEST, "SETTING400_1", "질문 알림 시간은 09:00부터 21:59 사이로 설정해 주세요.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
