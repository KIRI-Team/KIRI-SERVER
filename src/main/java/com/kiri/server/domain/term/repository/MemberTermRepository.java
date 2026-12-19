package com.kiri.server.domain.term.repository;

import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.term.entity.MemberTerm;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface MemberTermRepository extends JpaRepository<MemberTerm, Long> {

    List<MemberTerm> findAllByMember(Member member);


    @Query("""
            SELECT CASE WHEN COUNT(t) = 0 THEN true ELSE false END
            FROM Term t
            WHERE t.isRequired = true
              AND NOT EXISTS (
                  SELECT mt.id FROM MemberTerm mt
                  WHERE mt.term = t
                    AND mt.member.id = :memberId
                    AND mt.agreedAt IS NOT NULL
                    AND mt.termVersion = t.version
              )
            """)
    boolean areAllRequiredTermsAgreed(@Param("memberId") Long memberId);

    void deleteAllByMemberId(Long memberId);

    // 동의 기록이 없으면 저장하고 있으면 현재 버전과 동의 여부로 갱신한다. 동시에 요청돼도 DB가 한 문장으로 처리한다.
    // 버전과 동의 여부가 그대로면 갱신하지 않으므로, 같은 버전에 다시 동의하면 최초 동의일자가 유지된다.
    @Modifying
    @Query(value = """
            INSERT INTO member_term (member_id, term_id, term_version, agreed_at, created_at, updated_at)
            VALUES (:memberId, :termId, :termVersion,
                    CASE WHEN :isAgreed THEN CAST(:now AS TIMESTAMP) END, :now, NULL)
            ON CONFLICT ON CONSTRAINT uk_member_term
            DO UPDATE SET term_version = EXCLUDED.term_version,
                          agreed_at = EXCLUDED.agreed_at,
                          updated_at = :now
            WHERE member_term.term_version <> EXCLUDED.term_version
               OR (member_term.agreed_at IS NULL) <> (EXCLUDED.agreed_at IS NULL)
            """, nativeQuery = true)
    void upsertAgreement(@Param("memberId") Long memberId,
                         @Param("termId") Long termId,
                         @Param("termVersion") Integer termVersion,
                         @Param("isAgreed") boolean isAgreed,
                         @Param("now") LocalDateTime now);
}
