package com.kiri.server.domain.setting.repository;

import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.setting.entity.MemberSetting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface MemberSettingRepository extends JpaRepository<MemberSetting, Long> {
    void deleteAllByMemberId(Long memberId);
    Optional<MemberSetting> findByMember(Member member);

    Optional<MemberSetting> findByMemberId(Long memberId);

    // 설정 행이 없는 회원에게 기본값(전체 알림 켜짐, 20:00) 행을 만든다. 동시에 들어와도 회원당 1행만 남는다.
    @Modifying
    @Query(value = "INSERT INTO member_setting (member_id) VALUES (:memberId) ON CONFLICT (member_id) DO NOTHING", nativeQuery = true)
    void insertDefaultIfAbsent(@Param("memberId") Long memberId);
}
