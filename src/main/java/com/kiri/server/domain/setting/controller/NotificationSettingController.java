package com.kiri.server.domain.setting.controller;

import com.kiri.server.domain.setting.controller.docs.NotificationSettingControllerDocs;
import com.kiri.server.domain.setting.dto.SettingReqDTO;
import com.kiri.server.domain.setting.dto.SettingResDTO;
import com.kiri.server.domain.setting.exception.code.SettingSuccessCode;
import com.kiri.server.domain.setting.service.NotificationSettingService;
import com.kiri.server.global.apiPayload.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/members/notification-settings")
public class NotificationSettingController implements NotificationSettingControllerDocs {

    private final NotificationSettingService notificationSettingService;

    @Override
    @GetMapping
    public ApiResponse<SettingResDTO.NotificationSetting> getNotificationSetting(@AuthenticationPrincipal Long memberId) {
        return ApiResponse.onSuccess(SettingSuccessCode.GET_NOTIFICATION_SETTING,
                notificationSettingService.getNotificationSetting(memberId));
    }

    @Override
    @PatchMapping
    public ApiResponse<SettingResDTO.NotificationSetting> updateNotificationSetting(
            @AuthenticationPrincipal Long memberId,
            @Valid @RequestBody SettingReqDTO.UpdateNotification request
    ) {
        return ApiResponse.onSuccess(SettingSuccessCode.UPDATE_NOTIFICATION_SETTING,
                notificationSettingService.updateNotificationSetting(memberId, request));
    }
}
