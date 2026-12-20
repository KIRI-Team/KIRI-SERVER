package com.kiri.server.domain.setting.repository;

import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.setting.entity.MemberSetting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalTime;
import java.util.Optional;

@Repository
public interface MemberSettingRepository extends JpaRepository<MemberSetting, Long> {
    void deleteAllByMemberId(Long memberId);
    Optional<MemberSetting> findByMember(Member member);

    Optional<MemberSetting> findByMemberId(Long memberId);

    // 설정 행이 없을 때만 넣는다. 동시에 들어와도 회원당 1행만 남는다.
    // 값은 DB 기본값에 맡기지 않고 바인딩한다: TIME은 hibernate.jdbc.time_zone 변환을 거쳐 읽히므로 저장도 같은 변환을 거쳐야 한다.
    @Modifying
    @Query(value = """
            INSERT INTO member_setting (member_id, is_all_notification_enabled, regular_notification_time)
            VALUES (:memberId, :enabled, :reminderTime)
            ON CONFLICT (member_id) DO NOTHING
            """, nativeQuery = true)
    void insertIfAbsent(@Param("memberId") Long memberId,
                        @Param("enabled") boolean enabled,
                        @Param("reminderTime") LocalTime reminderTime);
}
