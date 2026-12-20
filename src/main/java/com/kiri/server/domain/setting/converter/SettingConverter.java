package com.kiri.server.domain.setting.converter;

import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.setting.dto.SettingResDTO;
import com.kiri.server.domain.setting.entity.MemberSetting;

public class SettingConverter {

    public static MemberSetting toMemberSetting(Member member) {
        return MemberSetting.builder()
                .member(member)
                .build();
    }

    public static SettingResDTO.NotificationSetting toNotificationSetting(MemberSetting setting) {
        return SettingResDTO.NotificationSetting.builder()
                .allNotificationEnabled(Boolean.TRUE.equals(setting.getIsAllNotificationEnabled()))
                .questionReminderTime(setting.getRegularNotificationTime())
                .build();
    }
}
