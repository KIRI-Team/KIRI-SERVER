package com.kiri.server.domain.mission.service;

import com.kiri.server.domain.character.entity.Character;
import com.kiri.server.domain.character.repository.CharacterRepository;
import com.kiri.server.domain.family.entity.Family;
import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.member.enums.FamilyRole;
import com.kiri.server.domain.member.repository.MemberRepository;
import com.kiri.server.domain.mission.converter.RecommendationReasonConverter;
import com.kiri.server.domain.mission.dto.MissionResDTO;
import com.kiri.server.domain.mission.entity.FamilyMissionRecommendation;
import com.kiri.server.domain.mission.repository.FamilyMissionRecommendationRepository;
import com.kiri.server.domain.question.entity.MemberAnswer;
import com.kiri.server.domain.question.repository.MemberAnswerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class RecommendationReasonReader {

    private final MemberRepository memberRepository;
    private final FamilyMissionRecommendationRepository familyMissionRecommendationRepository;
    private final MemberAnswerRepository memberAnswerRepository;
    private final CharacterRepository characterRepository;
    private final Clock clock;

    public Optional<WeeklyMission> read(Long memberId, Long missionId) {
        Family family = memberRepository.findByIdAndDeletedAtIsNull(memberId)
                .map(Member::getFamily)
                .orElse(null);
        if (family == null) {
            return Optional.empty();
        }

        LocalDateTime now = LocalDateTime.now(clock);
        return familyMissionRecommendationRepository
                .findFirstByFamilyIdAndStartedAtLessThanEqualAndEndedAtGreaterThanOrderByStartedAtDesc(family.getId(), now, now)
                .filter(recommendation -> recommendation.getMission().getId().equals(missionId))
                .map(recommendation -> new WeeklyMission(toReason(recommendation, family, memberId)));
    }

    private MissionResDTO.RecommendationReason toReason(FamilyMissionRecommendation recommendation, Family family, Long memberId) {
        MemberAnswer basis = RecommendationReasonConverter.usableBasis(recommendation);
        if (basis == null) {
            return null;
        }

        List<Member> familyMembers = memberRepository.findAllByFamilyAndDeletedAtIsNull(family);
        Map<Long, MemberAnswer> answersByMemberId = memberAnswerRepository.findAllByFamilyQuestion(basis.getFamilyQuestion()).stream()
                .collect(Collectors.toMap(answer -> answer.getMember().getId(), Function.identity()));
        Map<FamilyRole, String> characterImageUrls = characterRepository.findAll().stream()
                .collect(Collectors.toMap(Character::getRole, Character::getImageUrl));

        return RecommendationReasonConverter.toReason(basis, familyMembers, answersByMemberId, characterImageUrls, memberId);
    }

    public record WeeklyMission(MissionResDTO.RecommendationReason recommendationReason) {
    }
}
