package com.kiri.server.domain.setting.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalTime;

public class SettingReqDTO {

    // 보낸 항목만 바꾼다. 둘 다 생략하면 아무것도 바꾸지 않는다.
    public record UpdateNotification(
            @Schema(description = "전체 푸시 알림 수신 여부. 꺼도 알림함(인앱) 알림은 계속 쌓입니다.", example = "true", nullable = true)
            Boolean allNotificationEnabled,

            @Schema(description = "오늘의 질문 미응답 알림 시간 (HH:mm, 09:00~21:59, 분 단위)", type = "string", example = "20:00", nullable = true)
            @JsonFormat(pattern = "HH:mm")
            LocalTime questionReminderTime
    ) {}
}
