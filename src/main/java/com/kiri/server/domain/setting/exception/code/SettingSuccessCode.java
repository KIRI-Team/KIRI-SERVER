package com.kiri.server.domain.setting.exception.code;

import com.kiri.server.global.apiPayload.code.BaseSuccessCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum SettingSuccessCode implements BaseSuccessCode {

    GET_NOTIFICATION_SETTING(HttpStatus.OK, "SETTING200_1", "알림 설정 조회에 성공했습니다."),
    UPDATE_NOTIFICATION_SETTING(HttpStatus.OK, "SETTING200_2", "알림 설정이 변경되었습니다.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
