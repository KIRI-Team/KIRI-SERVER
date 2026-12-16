package com.kiri.server.domain.member.service;

import com.kiri.server.domain.member.dto.MemberDeviceReqDTO;
import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.member.enums.DeviceType;
import com.kiri.server.domain.member.exception.MemberException;
import com.kiri.server.domain.member.exception.code.MemberErrorCode;
import com.kiri.server.domain.member.repository.MemberDeviceRepository;
import com.kiri.server.domain.member.repository.MemberRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class MemberDeviceServiceTest {

    private static final Long MEMBER_ID = 1L;
    private static final MemberDeviceReqDTO.Register REQUEST =
            new MemberDeviceReqDTO.Register("token-new", DeviceType.IOS, "device-a");

    @Mock
    private MemberRepository memberRepository;

    @Mock
    private MemberDeviceRepository memberDeviceRepository;

    @InjectMocks
    private MemberDeviceService memberDeviceService;

    private final Member member = Member.builder().id(MEMBER_ID).build();

    @Test
    @DisplayName("회원을 잠그고 충돌 기기를 정리한 뒤 기기를 upsert한다.")
    void registerDevice_locksMemberThenUpserts() {
        given(memberRepository.findByIdForUpdate(MEMBER_ID)).willReturn(Optional.of(member));

        memberDeviceService.registerDevice(MEMBER_ID, REQUEST);

        InOrder inOrder = inOrder(memberRepository, memberDeviceRepository);
        inOrder.verify(memberRepository).findByIdForUpdate(MEMBER_ID);
        inOrder.verify(memberDeviceRepository).deleteConflictingDevices(MEMBER_ID, "device-a", "token-new");
        inOrder.verify(memberDeviceRepository)
                .upsert(eq(MEMBER_ID), eq("device-a"), eq("token-new"), eq("IOS"), any(LocalDateTime.class));
    }

    @Test
    @DisplayName("존재하지 않는 회원이면 MEMBER404_1 예외가 발생하고 기기를 저장하지 않는다.")
    void registerDevice_memberNotFound() {
        given(memberRepository.findByIdForUpdate(MEMBER_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> memberDeviceService.registerDevice(MEMBER_ID, REQUEST))
                .isInstanceOf(MemberException.class)
                .extracting("errorCode")
                .isEqualTo(MemberErrorCode.NOT_FOUND);

        verify(memberDeviceRepository, never()).upsert(anyLong(), anyString(), anyString(), anyString(), any());
    }
}
