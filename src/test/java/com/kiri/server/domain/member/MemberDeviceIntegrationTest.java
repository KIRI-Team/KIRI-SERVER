package com.kiri.server.domain.member;

import com.kiri.server.domain.member.dto.MemberDeviceReqDTO;
import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.member.entity.MemberDevice;
import com.kiri.server.domain.member.enums.DeviceType;
import com.kiri.server.domain.member.repository.MemberDeviceRepository;
import com.kiri.server.domain.member.repository.MemberRepository;
import com.kiri.server.domain.member.service.MemberDeviceService;
import com.kiri.server.domain.member.service.MemberService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class MemberDeviceIntegrationTest {

    @Autowired
    private MemberDeviceService memberDeviceService;

    @Autowired
    private MemberService memberService;

    @Autowired
    private MemberDeviceRepository memberDeviceRepository;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private EntityManager entityManager;

    private Member first;
    private Member second;

    @BeforeEach
    void setUp() {
        first = memberRepository.save(Member.builder().nickname("기기회원1").build());
        second = memberRepository.save(Member.builder().nickname("기기회원2").build());
        flushAndClear();
    }

    @Test
    @DisplayName("로그아웃하면 그 회원의 기기만 모두 삭제한다.")
    void logout_deletesMemberDevices() {
        memberDeviceService.registerDevice(first.getId(), register("token-a", "device-a"));
        memberDeviceService.registerDevice(first.getId(), register("token-b", "device-b"));
        memberDeviceService.registerDevice(second.getId(), register("token-c", "device-c"));
        flushAndClear();

        memberService.logout(first.getId());
        flushAndClear();

        assertThat(memberDeviceRepository.findAllByMemberId(first.getId())).isEmpty();
        assertThat(memberDeviceRepository.findAllByMemberId(second.getId()))
                .extracting(MemberDevice::getDeviceIdentifier).containsExactly("device-c");
    }

    @Test
    @DisplayName("다른 회원이 같은 기기로 등록하면 이전 회원의 기기 행을 삭제한다.")
    void register_sameDeviceIdentifier_removesOtherMemberDevice() {
        memberDeviceService.registerDevice(first.getId(), register("token-a", "device-a"));
        flushAndClear();

        memberDeviceService.registerDevice(second.getId(), register("token-new", "device-a"));
        flushAndClear();

        assertThat(memberDeviceRepository.findAllByMemberId(first.getId())).isEmpty();
        assertThat(memberDeviceRepository.findAllByMemberId(second.getId()))
                .extracting(MemberDevice::getFcmToken).containsExactly("token-new");
    }

    @Test
    @DisplayName("다른 회원이 같은 FCM 토큰으로 등록하면 이전 회원의 기기 행을 삭제한다.")
    void register_sameFcmToken_removesOtherMemberDevice() {
        memberDeviceService.registerDevice(first.getId(), register("token-a", "device-a"));
        flushAndClear();

        memberDeviceService.registerDevice(second.getId(), register("token-a", "device-b"));
        flushAndClear();

        assertThat(memberDeviceRepository.findAllByMemberId(first.getId())).isEmpty();
        assertThat(memberDeviceRepository.findAllByMemberId(second.getId()))
                .extracting(MemberDevice::getDeviceIdentifier).containsExactly("device-b");
    }

    @Test
    @DisplayName("같은 회원이 같은 기기로 다시 등록하면 기존 행을 갱신한다.")
    void register_sameMemberAndDevice_updatesInPlace() {
        memberDeviceService.registerDevice(first.getId(), register("token-a", "device-a"));
        flushAndClear();
        Long deviceId = memberDeviceRepository.findAllByMemberId(first.getId()).get(0).getId();

        memberDeviceService.registerDevice(first.getId(), register("token-b", "device-a"));
        flushAndClear();

        assertThat(memberDeviceRepository.findAllByMemberId(first.getId()))
                .singleElement()
                .satisfies(device -> {
                    assertThat(device.getId()).isEqualTo(deviceId);
                    assertThat(device.getFcmToken()).isEqualTo("token-b");
                });
    }

    @Test
    @DisplayName("같은 회원이 같은 기기와 같은 FCM 토큰으로 다시 등록하면 기존 행 하나만 남는다.")
    void register_sameMemberDeviceAndToken_keepsSingleRow() {
        memberDeviceService.registerDevice(first.getId(), register("token-a", "device-a"));
        flushAndClear();
        Long deviceId = memberDeviceRepository.findAllByMemberId(first.getId()).get(0).getId();

        memberDeviceService.registerDevice(first.getId(), register("token-a", "device-a"));
        flushAndClear();

        assertThat(memberDeviceRepository.findAllByMemberId(first.getId()))
                .singleElement()
                .satisfies(device -> {
                    assertThat(device.getId()).isEqualTo(deviceId);
                    assertThat(device.getFcmToken()).isEqualTo("token-a");
                });
    }

    @Test
    @DisplayName("같은 회원이 같은 FCM 토큰을 다른 기기 식별자로 등록하면 이전 행을 삭제한다.")
    void register_sameMemberSameFcmToken_removesOldDevice() {
        memberDeviceService.registerDevice(first.getId(), register("token-a", "device-a"));
        flushAndClear();

        memberDeviceService.registerDevice(first.getId(), register("token-a", "device-b"));
        flushAndClear();

        assertThat(memberDeviceRepository.findAllByMemberId(first.getId()))
                .extracting(MemberDevice::getDeviceIdentifier).containsExactly("device-b");
    }

    private MemberDeviceReqDTO.Register register(String fcmToken, String deviceIdentifier) {
        return new MemberDeviceReqDTO.Register(fcmToken, DeviceType.ANDROID, deviceIdentifier);
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
