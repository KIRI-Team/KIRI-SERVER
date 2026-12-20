package com.kiri.server.domain.setting.service;

import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.member.exception.MemberException;
import com.kiri.server.domain.member.exception.code.MemberErrorCode;
import com.kiri.server.domain.member.repository.MemberRepository;
import com.kiri.server.domain.setting.converter.SettingConverter;
import com.kiri.server.domain.setting.dto.SettingReqDTO;
import com.kiri.server.domain.setting.dto.SettingResDTO;
import com.kiri.server.domain.setting.entity.MemberSetting;
import com.kiri.server.domain.setting.exception.SettingException;
import com.kiri.server.domain.setting.exception.code.SettingErrorCode;
import com.kiri.server.domain.setting.repository.MemberSettingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalTime;

@Service
@RequiredArgsConstructor
public class NotificationSettingService {

    // 알림 정책 결정 9: 질문 알림 시간은 방해 금지 시간(22:00~09:00)을 피해 09:00~21:59로 제한
    static final LocalTime EARLIEST_REMINDER_TIME = LocalTime.of(9, 0);
    static final LocalTime LATEST_REMINDER_TIME = LocalTime.of(21, 59);

    private final MemberRepository memberRepository;
    private final MemberSettingRepository memberSettingRepository;

    @Transactional
    public SettingResDTO.NotificationSetting getNotificationSetting(Long memberId) {
        return SettingConverter.toNotificationSetting(getOrCreate(memberId));
    }

    @Transactional
    public SettingResDTO.NotificationSetting updateNotificationSetting(Long memberId, SettingReqDTO.UpdateNotification request) {
        LocalTime time = request.questionReminderTime();
        if (time != null && !isAllowedReminderTime(time)) {
            throw new SettingException(SettingErrorCode.INVALID_REMINDER_TIME);
        }

        MemberSetting setting = getOrCreate(memberId);

        if (request.allNotificationEnabled() != null) {
            setting.updateAllNotificationEnabled(request.allNotificationEnabled());
        }
        if (time != null) {
            setting.updateRegularNotificationTime(time);
        }
        return SettingConverter.toNotificationSetting(setting);
    }

    static boolean isAllowedReminderTime(LocalTime time) {
        // 스케줄러가 분 단위로 비교하므로 초가 있으면 알림이 나가지 않는다
        return time.getSecond() == 0 && time.getNano() == 0
                && !time.isBefore(EARLIEST_REMINDER_TIME) && !time.isAfter(LATEST_REMINDER_TIME);
    }

    // 가입 때 설정 행을 만들지만, 그 전에 가입한 회원처럼 행이 없으면 기본값으로 만든다
    private MemberSetting getOrCreate(Long memberId) {
        Member member = memberRepository.findById(memberId)
                .filter(m -> !m.isWithdrawn())
                .orElseThrow(() -> new MemberException(MemberErrorCode.NOT_FOUND));

        return memberSettingRepository.findByMember(member).orElseGet(() -> {
            MemberSetting defaults = SettingConverter.toMemberSetting(member);
            memberSettingRepository.insertIfAbsent(member.getId(), defaults.getIsAllNotificationEnabled(), defaults.getRegularNotificationTime());
            return memberSettingRepository.findByMemberId(member.getId()).orElseThrow();
        });
    }
}
