package com.kiri.server.domain.member.repository;

import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.member.entity.MemberDevice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface MemberDeviceRepository extends JpaRepository<MemberDevice, Long> {

    Optional<MemberDevice> findByMemberAndDeviceIdentifier(Member member, String deviceIdentifier);
    void deleteAllByMemberId(Long memberId);
    List<MemberDevice> findAllByMemberId(Long memberId);
    Optional<MemberDevice> findByFcmToken(String fcmToken);
    @Transactional
    @Modifying
    @Query("DELETE FROM MemberDevice md WHERE md.fcmToken = :fcmToken")
    void deleteByFcmToken(@Param("fcmToken") String fcmToken);
    @Transactional
    @Modifying
    @Query("DELETE FROM MemberDevice md WHERE (md.deviceIdentifier = :deviceIdentifier AND md.member.id <> :memberId) "
            + "OR (md.fcmToken = :fcmToken AND NOT (md.member.id = :memberId AND md.deviceIdentifier = :deviceIdentifier))")
    void deleteConflictingDevices(@Param("memberId") Long memberId,
                                  @Param("deviceIdentifier") String deviceIdentifier,
                                  @Param("fcmToken") String fcmToken);

    // 같은 회원·기기 행이 없으면 저장하고 있으면 토큰과 기기 종류를 갱신한다. 동시에 요청돼도 DB가 한 문장으로 처리한다.
    // 값이 그대로면 갱신하지 않아 updated_at도 유지된다.
    @Transactional
    @Modifying
    @Query(value = """
            INSERT INTO member_device (member_id, device_identifier, fcm_token, device_type, created_at, updated_at)
            VALUES (:memberId, :deviceIdentifier, :fcmToken, :deviceType, :now, NULL)
            ON CONFLICT ON CONSTRAINT uk_member_device
            DO UPDATE SET fcm_token = EXCLUDED.fcm_token,
                          device_type = EXCLUDED.device_type,
                          updated_at = :now
            WHERE member_device.fcm_token <> EXCLUDED.fcm_token
               OR member_device.device_type <> EXCLUDED.device_type
            """, nativeQuery = true)
    void upsert(@Param("memberId") Long memberId,
                @Param("deviceIdentifier") String deviceIdentifier,
                @Param("fcmToken") String fcmToken,
                @Param("deviceType") String deviceType,
                @Param("now") LocalDateTime now);
}
