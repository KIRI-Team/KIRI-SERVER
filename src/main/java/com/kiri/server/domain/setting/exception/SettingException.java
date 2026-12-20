package com.kiri.server.domain.setting.exception;

import com.kiri.server.global.apiPayload.code.BaseErrorCode;
import com.kiri.server.global.apiPayload.exception.ProjectException;

public class SettingException extends ProjectException {
    public SettingException(BaseErrorCode errorCode) {
        super(errorCode);
    }
}
