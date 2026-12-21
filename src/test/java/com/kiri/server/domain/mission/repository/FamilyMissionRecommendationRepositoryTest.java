package com.kiri.server.domain.mission.repository;

import com.kiri.server.domain.family.entity.Family;
import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.mission.converter.FamilyMissionRecommendationConverter;
import com.kiri.server.domain.mission.entity.FamilyMissionRecommendation;
import com.kiri.server.domain.mission.entity.Mission;
import com.kiri.server.domain.mission.enums.Category;
import com.kiri.server.domain.mission.enums.MissionType;
import com.kiri.server.domain.place.entity.Place;
import com.kiri.server.domain.place.enums.PlaceType;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JpaConfig.class)
class FamilyMissionRecommendationRepositoryTest {

    // 4주 전 월요일
    private static final LocalDateTime SINCE = LocalDate.of(2026, 11, 23).atStartOfDay();

    @Autowired
    private FamilyMissionRecommendationRepository familyMissionRecommendationRepository;

    @Autowired
    private TestEntityManager em;

    @Test
    @DisplayName("since 이후 시작한 이 가족 주간 미션의 추천 근거 질문만 찾는다.")
    void findBasisFamilyQuestionIdsStartedSince() {
        Family family = persistFamily("근거질문테스트가족", "근거질문테스트아빠");
        Family otherFamily = persistFamily("근거질문테스트이웃", "근거질문테스트이웃아빠");
        Member mom = em.persist(Member.builder().nickname("근거질문테스트엄마").family(family).build());
        Member neighbor = em.persist(Member.builder().nickname("근거질문테스트이웃엄마").family(otherFamily).build());
        Mission mission = persistMission();

        Question question = em.persist(Question.builder().content("근거질문테스트 질문").build());
        FamilyQuestion recentQuestion = persistFamilyQuestion(family, question, SINCE.toLocalDate().minusDays(1));
        FamilyQuestion oldQuestion = persistFamilyQuestion(family, question, SINCE.toLocalDate().minusDays(8));
        FamilyQuestion neighborQuestion = persistFamilyQuestion(otherFamily, question, SINCE.toLocalDate().minusDays(1));

        // since 당일에 시작한 주간 미션은 포함
        persistRecommendation(family, mission, SINCE, persistAnswer(mom, recentQuestion));
        // since 전에 시작한 주간 미션은 제외
        persistRecommendation(family, mission, SINCE.minusWeeks(1), persistAnswer(mom, oldQuestion));
        // 근거가 없는 주간 미션은 제외
        persistRecommendation(family, mission, SINCE.plusWeeks(1), null);
        // 다른 가족의 주간 미션은 제외
        persistRecommendation(otherFamily, mission, SINCE, persistAnswer(neighbor, neighborQuestion));
        em.flush();
        em.clear();

        assertThat(familyMissionRecommendationRepository.findBasisFamilyQuestionIdsStartedSince(family.getId(), SINCE))
                .containsExactly(recentQuestion.getId());
    }

    private Family persistFamily(String name, String ownerNickname) {
        Member owner = em.persist(Member.builder().nickname(ownerNickname).build());
        return em.persist(Family.builder().name(name).owner(owner).build());
    }

    private Mission persistMission() {
        Place place = em.persist(Place.builder()
                .name("여의도 한강공원")
                .placeType(PlaceType.TOURIST_SPOT)
                .regionCode("11560")
                .latitude(new BigDecimal("37.5284000"))
                .longitude(new BigDecimal("126.9330000"))
                .build());
        return em.persist(Mission.builder()
                .place(place)
                .title("여의도 한강공원 산책하기")
                .description("한강을 따라 걷는 공원이다.")
                .category(Category.OUTDOOR)
                .missionType(MissionType.PERMANENT)
                .build());
    }

    private FamilyQuestion persistFamilyQuestion(Family family, Question question, LocalDate date) {
        return em.persist(FamilyQuestion.builder().family(family).question(question).questionDate(date).build());
    }

    private MemberAnswer persistAnswer(Member member, FamilyQuestion familyQuestion) {
        return em.persist(MemberAnswer.builder().member(member).familyQuestion(familyQuestion).content("한강 보면서 천천히 걷기").build());
    }

    private void persistRecommendation(Family family, Mission mission, LocalDateTime startedAt, MemberAnswer basis) {
        FamilyMissionRecommendation recommendation = FamilyMissionRecommendationConverter.toFamilyMissionRecommendation(
                family, mission, new BigDecimal("0.5"), 1, startedAt, startedAt.plusWeeks(1));
        if (basis != null) {
            recommendation.recordBasis(basis);
        }
        em.persist(recommendation);
    }
}
