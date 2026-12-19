package com.kiri.server.domain.member.service;

import com.kiri.server.domain.member.dto.MemberDeviceReqDTO;
import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.member.entity.MemberDevice;
import com.kiri.server.domain.member.exception.MemberException;
import com.kiri.server.domain.member.exception.code.MemberDeviceErrorCode;
import com.kiri.server.domain.member.exception.code.MemberErrorCode;
import com.kiri.server.domain.member.repository.MemberDeviceRepository;
import com.kiri.server.domain.member.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class MemberDeviceService {

    private final MemberRepository memberRepository;
    private final MemberDeviceRepository memberDeviceRepository;

    @Transactional
    public void registerDevice(Long memberId, MemberDeviceReqDTO.Register dto) {
        memberRepository.findByIdForUpdate(memberId)
                .orElseThrow(() -> new MemberException(MemberErrorCode.NOT_FOUND));

        memberDeviceRepository.deleteConflictingDevices(memberId, dto.deviceIdentifier(), dto.fcmToken());

        // 조회 후 저장하면 동시 요청끼리 둘 다 "없음"으로 보고 저장하다 유니크 제약에 막히므로, 저장·갱신을 upsert 한 번으로 처리
        memberDeviceRepository.upsert(memberId, dto.deviceIdentifier(), dto.fcmToken(),
                dto.deviceType().name(), LocalDateTime.now());
    }

    @Transactional
    public void deleteDevice(Long memberId, String deviceIdentifier) {
        Member member = memberRepository.findByIdForUpdate(memberId)
                .orElseThrow(() -> new MemberException(MemberErrorCode.NOT_FOUND));

        MemberDevice memberDevice = memberDeviceRepository.findByMemberAndDeviceIdentifier(member, deviceIdentifier)
                .orElseThrow(() -> new MemberException(MemberDeviceErrorCode.DEVICE_NOT_FOUND));

        memberDeviceRepository.delete(memberDevice);
    }
}
