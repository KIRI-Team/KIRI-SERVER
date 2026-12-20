package com.kiri.server.domain.mission.service;

import com.kiri.server.domain.character.entity.Character;
import com.kiri.server.domain.character.repository.CharacterRepository;
import com.kiri.server.domain.family.entity.Family;
import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.member.enums.FamilyRole;
import com.kiri.server.domain.member.repository.MemberRepository;
import com.kiri.server.domain.mission.dto.MissionResDTO;
import com.kiri.server.domain.mission.entity.FamilyMissionRecommendation;
import com.kiri.server.domain.mission.entity.Mission;
import com.kiri.server.domain.mission.repository.FamilyMissionRecommendationRepository;
import com.kiri.server.domain.question.entity.FamilyQuestion;
import com.kiri.server.domain.question.entity.MemberAnswer;
import com.kiri.server.domain.question.entity.Question;
import com.kiri.server.domain.question.repository.MemberAnswerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class RecommendationReasonReaderTest {

    private static final Long FAMILY_ID = 1L;
    private static final Long MISSION_ID = 10L;
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-23T03:00:00Z"), ZoneId.of("Asia/Seoul"));

    @Mock
    private MemberRepository memberRepository;

    @Mock
    private FamilyMissionRecommendationRepository familyMissionRecommendationRepository;

    @Mock
    private MemberAnswerRepository memberAnswerRepository;

    @Mock
    private CharacterRepository characterRepository;

    private RecommendationReasonReader reader;

    private Family family;
    private Member mom;
    private Member dad;
    private Member daughter;
    private FamilyQuestion familyQuestion;
    private MemberAnswer momAnswer;
    private MemberAnswer daughterAnswer;

    @BeforeEach
    void setUp() {
        reader = new RecommendationReasonReader(memberRepository, familyMissionRecommendationRepository,
                memberAnswerRepository, characterRepository, CLOCK);

        family = Family.builder().id(FAMILY_ID).build();
        mom = member(3L, "마마", FamilyRole.MOTHER, family);
        dad = member(4L, "빠빠", FamilyRole.FATHER, family);
        daughter = member(5L, "딸", FamilyRole.DAUGHTER, family);

        familyQuestion = FamilyQuestion.builder()
                .id(20L)
                .family(family)
                .question(Question.builder().content("이번 주말, 가족과 가장 하고 싶은 건?").build())
                .questionDate(LocalDate.of(2026, 12, 17))
                .build();
        momAnswer = answer(30L, mom, "한강 보면서 천천히 걷기");
        daughterAnswer = answer(31L, daughter, "축제 공연 보기");
    }

    @Test
    @DisplayName("내 가족의 이번 주 미션이 아니면 비어 있다.")
    void read_notWeeklyMission() {
        given(memberRepository.findByIdAndDeletedAtIsNull(daughter.getId())).willReturn(Optional.of(daughter));
        stubCurrentRecommendation(recommendation(99L, momAnswer));

        assertThat(reader.read(daughter.getId(), MISSION_ID)).isEmpty();
    }

    @Test
    @DisplayName("가족이 없는 회원은 비어 있다.")
    void read_noFamily() {
        Member alone = member(7L, "혼자", null, null);
        given(memberRepository.findByIdAndDeletedAtIsNull(alone.getId())).willReturn(Optional.of(alone));

        assertThat(reader.read(alone.getId(), MISSION_ID)).isEmpty();
        verifyNoInteractions(familyMissionRecommendationRepository);
    }

    @Test
    @DisplayName("이번 주 미션이지만 근거 답변이 없으면 추천 사유는 null이다.")
    void read_noBasis() {
        given(memberRepository.findByIdAndDeletedAtIsNull(daughter.getId())).willReturn(Optional.of(daughter));
        stubCurrentRecommendation(recommendation(MISSION_ID, null));

        Optional<RecommendationReasonReader.WeeklyMission> result = reader.read(daughter.getId(), MISSION_ID);

        assertThat(result).isPresent();
        assertThat(result.get().recommendationReason()).isNull();
        verifyNoInteractions(memberAnswerRepository);
    }

    @Test
    @DisplayName("대표 답변자, 답한 구성원, 답하지 않은 구성원 순으로 담고 탈퇴한 구성원은 뺀다.")
    void read_reason() {
        Member withdrawnSon = Member.builder().id(6L).nickname(null).family(family)
                .deletedAt(LocalDateTime.of(2026, 12, 20, 10, 0)).build();
        MemberAnswer withdrawnAnswer = answer(32L, withdrawnSon, "놀이공원 가기");

        given(memberRepository.findByIdAndDeletedAtIsNull(daughter.getId())).willReturn(Optional.of(daughter));
        stubCurrentRecommendation(recommendation(MISSION_ID, momAnswer));
        given(memberRepository.findAllByFamilyAndDeletedAtIsNull(family)).willReturn(List.of(dad, daughter, mom));
        given(memberAnswerRepository.findAllByFamilyQuestion(familyQuestion))
                .willReturn(List.of(daughterAnswer, withdrawnAnswer, momAnswer));
        given(characterRepository.findAll()).willReturn(List.of(
                character(FamilyRole.MOTHER, "mother.png"),
                character(FamilyRole.FATHER, "father.png"),
                character(FamilyRole.DAUGHTER, "daughter.png"),
                character(FamilyRole.SON, "son.png")));

        MissionResDTO.RecommendationReason reason = reader.read(daughter.getId(), MISSION_ID)
                .orElseThrow()
                .recommendationReason();

        assertThat(reason.headline())
                .extracting(MissionResDTO.ReasonAnswer::nickname, MissionResDTO.ReasonAnswer::answer,
                        MissionResDTO.ReasonAnswer::characterImageUrl)
                .containsExactly("마마", "한강 보면서 천천히 걷기", "mother.png");
        assertThat(reason.question()).isEqualTo("이번 주말, 가족과 가장 하고 싶은 건?");
        assertThat(reason.questionDate()).isEqualTo(LocalDate.of(2026, 12, 17));
        assertThat(reason.answers())
                .extracting(MissionResDTO.ReasonAnswer::memberId, MissionResDTO.ReasonAnswer::isMe,
                        MissionResDTO.ReasonAnswer::isAnswered, MissionResDTO.ReasonAnswer::answer)
                .containsExactly(
                        tuple(3L, false, true, "한강 보면서 천천히 걷기"),
                        tuple(5L, true, true, "축제 공연 보기"),
                        tuple(4L, false, false, null));
    }

    @Test
    @DisplayName("대표 답변자가 탈퇴했으면 추천 사유는 null이다.")
    void read_withdrawnAuthor() {
        Member withdrawnMom = Member.builder().id(3L).nickname(null).family(family)
                .deletedAt(LocalDateTime.of(2026, 12, 20, 10, 0)).build();
        MemberAnswer basis = answer(30L, withdrawnMom, "한강 보면서 천천히 걷기");

        given(memberRepository.findByIdAndDeletedAtIsNull(daughter.getId())).willReturn(Optional.of(daughter));
        stubCurrentRecommendation(recommendation(MISSION_ID, basis));

        Optional<RecommendationReasonReader.WeeklyMission> result = reader.read(daughter.getId(), MISSION_ID);

        assertThat(result).isPresent();
        assertThat(result.get().recommendationReason()).isNull();
        verifyNoInteractions(memberAnswerRepository);
    }

    private void stubCurrentRecommendation(FamilyMissionRecommendation recommendation) {
        given(familyMissionRecommendationRepository
                .findFirstByFamilyIdAndStartedAtLessThanEqualAndEndedAtGreaterThanOrderByStartedAtDesc(
                        eq(FAMILY_ID), any(LocalDateTime.class), any(LocalDateTime.class)))
                .willReturn(Optional.of(recommendation));
    }

    private FamilyMissionRecommendation recommendation(Long missionId, MemberAnswer basis) {
        LocalDateTime startedAt = LocalDateTime.of(2026, 12, 21, 0, 0);
        return FamilyMissionRecommendation.builder()
                .family(family)
                .mission(Mission.builder().id(missionId).build())
                .recommendationScore(new BigDecimal("0.9"))
                .recommendationRank(1)
                .startedAt(startedAt)
                .endedAt(startedAt.plusWeeks(1))
                .basisAnswer(basis)
                .build();
    }

    private Member member(Long id, String nickname, FamilyRole familyRole, Family family) {
        return Member.builder().id(id).nickname(nickname).familyRole(familyRole).family(family).build();
    }

    private MemberAnswer answer(Long id, Member member, String content) {
        return MemberAnswer.builder().id(id).member(member).familyQuestion(familyQuestion).content(content).build();
    }

    private Character character(FamilyRole role, String imageUrl) {
        return Character.builder().role(role).name(role.name()).imageUrl(imageUrl).build();
    }
}
