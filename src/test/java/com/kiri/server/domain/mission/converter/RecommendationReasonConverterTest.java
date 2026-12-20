package com.kiri.server.domain.mission.converter;

import com.kiri.server.domain.family.entity.Family;
import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.mission.entity.FamilyMissionRecommendation;
import com.kiri.server.domain.mission.entity.Mission;
import com.kiri.server.domain.question.entity.MemberAnswer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class RecommendationReasonConverterTest {

    private final Family family = Family.builder().id(1L).build();

    @Test
    @DisplayName("받침 없는 닉네임은 '가', 받침 있는 닉네임은 '이'를 붙여 추천 문장을 만든다.")
    void toSentence_particle() {
        assertThat(RecommendationReasonConverter.toSentence(answer(member("마마", family), "한강 보면서 천천히 걷기")))
                .isEqualTo("마마가 \"한강 보면서 천천히 걷기\"라고 답해서 추천했어요");
        assertThat(RecommendationReasonConverter.toSentence(answer(member("민준", family), "축제 공연 보기")))
                .isEqualTo("민준이 \"축제 공연 보기\"라고 답해서 추천했어요");
    }

    @Test
    @DisplayName("답변이 20자를 넘으면 줄이고 줄바꿈은 공백 하나로 바꾼다.")
    void toSentence_shorten() {
        String content = "주말에는\n한강에서 자전거 타고 치킨 먹으면서 노을 보기";

        assertThat(RecommendationReasonConverter.toSentence(answer(member("마마", family), content)))
                .isEqualTo("마마가 \"주말에는 한강에서 자전거 타고 치킨…\"라고 답해서 추천했어요");
    }

    @Test
    @DisplayName("근거 답변이 없으면 추천 문장은 null이다.")
    void toSentence_noBasis() {
        assertThat(RecommendationReasonConverter.toSentence(null)).isNull();
    }

    @Test
    @DisplayName("근거 답변자가 탈퇴했거나 다른 가족이면 근거로 쓰지 않는다.")
    void usableBasis() {
        MemberAnswer valid = answer(member("마마", family), "한강 보면서 천천히 걷기");
        MemberAnswer withdrawn = answer(Member.builder().id(3L).family(family)
                .deletedAt(LocalDateTime.of(2026, 12, 20, 10, 0)).build(), "한강 보면서 천천히 걷기");
        MemberAnswer otherFamily = answer(member("마마", Family.builder().id(2L).build()), "한강 보면서 천천히 걷기");

        assertThat(RecommendationReasonConverter.usableBasis(recommendation(valid))).isSameAs(valid);
        assertThat(RecommendationReasonConverter.usableBasis(recommendation(withdrawn))).isNull();
        assertThat(RecommendationReasonConverter.usableBasis(recommendation(otherFamily))).isNull();
        assertThat(RecommendationReasonConverter.usableBasis(recommendation(null))).isNull();
    }

    private Member member(String nickname, Family family) {
        return Member.builder().id(3L).nickname(nickname).family(family).build();
    }

    private MemberAnswer answer(Member member, String content) {
        return MemberAnswer.builder().id(30L).member(member).content(content).build();
    }

    private FamilyMissionRecommendation recommendation(MemberAnswer basis) {
        LocalDateTime startedAt = LocalDateTime.of(2026, 12, 21, 0, 0);
        return FamilyMissionRecommendation.builder()
                .family(family)
                .mission(Mission.builder().id(10L).build())
                .recommendationScore(new BigDecimal("0.9"))
                .recommendationRank(1)
                .startedAt(startedAt)
                .endedAt(startedAt.plusWeeks(1))
                .basisAnswer(basis)
                .build();
    }
}
