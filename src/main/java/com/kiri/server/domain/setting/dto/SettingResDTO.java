package com.kiri.server.domain.setting.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

import java.time.LocalTime;

public class SettingResDTO {

    @Builder
    public record NotificationSetting(
            @Schema(description = "전체 푸시 알림 수신 여부", example = "true")
            boolean allNotificationEnabled,

            @Schema(description = "오늘의 질문 미응답 알림 시간 (HH:mm)", type = "string", example = "20:00")
            @JsonFormat(pattern = "HH:mm")
            LocalTime questionReminderTime
    ) {}
}
