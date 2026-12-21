package com.kiri.server.domain.question.repository;

import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.question.entity.FamilyQuestion;
import com.kiri.server.domain.question.entity.MemberAnswer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MemberAnswerRepository extends JpaRepository<MemberAnswer, Long> {
    Optional<MemberAnswer> findByFamilyQuestionAndMember(FamilyQuestion familyQuestion, Member member);

    List<MemberAnswer> findAllByFamilyQuestion(FamilyQuestion familyQuestion);

    List<MemberAnswer> findAllByMemberId(Long memberId);
    List<MemberAnswer> findAllByMember_IdIn(Collection<Long> memberIds);

    boolean existsByFamilyQuestionAndMember(FamilyQuestion familyQuestion, Member member);

    // 주간 미션 추천 근거 후보: 기간 안 가족 질문에 지금 가족 구성원(탈퇴 제외)이 단 답변, 최근 질문 순
    @Query("""
            SELECT ma
            FROM MemberAnswer ma
            JOIN FETCH ma.familyQuestion fq
            JOIN FETCH fq.question
            JOIN ma.member m
            WHERE fq.family.id = :familyId
              AND fq.questionDate >= :fromDate
              AND fq.questionDate < :toDate
              AND m.family.id = :familyId
              AND m.deletedAt IS NULL
            ORDER BY fq.questionDate DESC, ma.id ASC
            """)
    List<MemberAnswer> findBasisCandidates(@Param("familyId") Long familyId, @Param("fromDate") LocalDate fromDate, @Param("toDate") LocalDate toDate);
}
