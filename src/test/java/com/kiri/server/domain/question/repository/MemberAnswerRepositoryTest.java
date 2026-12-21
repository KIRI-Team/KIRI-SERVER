package com.kiri.server.domain.question.repository;

import com.kiri.server.domain.family.entity.Family;
import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.question.entity.FamilyQuestion;
import com.kiri.server.domain.question.entity.MemberAnswer;
import com.kiri.server.domain.question.entity.Question;
import com.kiri.server.global.config.JpaConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JpaConfig.class)
class MemberAnswerRepositoryTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 21);

    @Autowired
    private MemberAnswerRepository memberAnswerRepository;

    @Autowired
    private TestEntityManager em;

    @Test
    @DisplayName("추천 근거 후보는 기간 안 가족 질문에 지금 가족 구성원이 단 답변만 최근 질문 순으로 찾는다.")
    void findBasisCandidates() {
        Family family = persistFamily("근거후보테스트가족", "근거후보테스트아빠");
        Family otherFamily = persistFamily("근거후보테스트이웃", "근거후보테스트이웃아빠");
        Member mom = persistMember("근거후보테스트엄마", family);
        Member kid = persistMember("근거후보테스트아이", family);
        // 이 가족 질문에 답한 뒤 다른 가족으로 옮긴 구성원
        Member moved = persistMember("근거후보테스트이사", otherFamily);
        Member withdrawn = persistWithdrawnMember("근거후보테스트탈퇴", family);

        Question question = em.persist(Question.builder().content("근거후보테스트 질문").build());
        FamilyQuestion yesterday = persistFamilyQuestion(family, question, TODAY.minusDays(1));
        FamilyQuestion lastWeek = persistFamilyQuestion(family, question, TODAY.minusDays(7));
        FamilyQuestion oldest = persistFamilyQuestion(family, question, TODAY.minusDays(90));
        FamilyQuestion tooOld = persistFamilyQuestion(family, question, TODAY.minusDays(91));
        FamilyQuestion today = persistFamilyQuestion(family, question, TODAY);
        FamilyQuestion neighborQuestion = persistFamilyQuestion(otherFamily, question, TODAY.minusDays(1));

        MemberAnswer kidYesterday = persistAnswer(kid, yesterday, "아이 어제 답변");
        MemberAnswer momYesterday = persistAnswer(mom, yesterday, "엄마 어제 답변");
        MemberAnswer momLastWeek = persistAnswer(mom, lastWeek, "엄마 지난주 답변");
        MemberAnswer momOldest = persistAnswer(mom, oldest, "엄마 90일 전 답변");
        persistAnswer(mom, tooOld, "엄마 91일 전 답변");
        persistAnswer(mom, today, "엄마 오늘 답변");
        persistAnswer(moved, lastWeek, "옮긴 구성원 답변");
        persistAnswer(withdrawn, lastWeek, "탈퇴한 구성원 답변");
        persistAnswer(moved, neighborQuestion, "이웃 가족 질문 답변");
        em.flush();
        em.clear();

        List<MemberAnswer> answers = memberAnswerRepository.findBasisCandidates(family.getId(), TODAY.minusDays(90), TODAY);

        assertThat(answers).extracting(MemberAnswer::getId)
                .containsExactly(kidYesterday.getId(), momYesterday.getId(), momLastWeek.getId(), momOldest.getId());
    }

    private Family persistFamily(String name, String ownerNickname) {
        Member owner = em.persist(Member.builder().nickname(ownerNickname).build());
        return em.persist(Family.builder().name(name).owner(owner).build());
    }

    private Member persistMember(String nickname, Family family) {
        return em.persist(Member.builder().nickname(nickname).family(family).build());
    }

    private Member persistWithdrawnMember(String nickname, Family family) {
        Member member = Member.builder().nickname(nickname).family(family).build();
        member.withdraw();
        return em.persist(member);
    }

    private FamilyQuestion persistFamilyQuestion(Family family, Question question, LocalDate date) {
        return em.persist(FamilyQuestion.builder().family(family).question(question).questionDate(date).build());
    }

    private MemberAnswer persistAnswer(Member member, FamilyQuestion familyQuestion, String content) {
        return em.persist(MemberAnswer.builder().member(member).familyQuestion(familyQuestion).content(content).build());
    }
}
