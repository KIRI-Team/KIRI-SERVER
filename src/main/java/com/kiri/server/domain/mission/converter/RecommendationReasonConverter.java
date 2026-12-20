package com.kiri.server.domain.mission.converter;

import com.kiri.server.domain.family.entity.Family;
import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.member.enums.FamilyRole;
import com.kiri.server.domain.mission.dto.MissionResDTO;
import com.kiri.server.domain.mission.entity.FamilyMissionRecommendation;
import com.kiri.server.domain.question.entity.FamilyQuestion;
import com.kiri.server.domain.question.entity.MemberAnswer;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

public class RecommendationReasonConverter {

    private static final int SENTENCE_QUOTE_MAX_LENGTH = 20;

    public static MemberAnswer usableBasis(FamilyMissionRecommendation recommendation) {
        MemberAnswer basis = recommendation.getBasisAnswer();
        if (basis == null) {
            return null;
        }

        Member author = basis.getMember();
        Family authorFamily = author.getFamily();
        if (author.isWithdrawn() || authorFamily == null
                || !authorFamily.getId().equals(recommendation.getFamily().getId())) {
            return null;
        }
        return basis;
    }

    public static MissionResDTO.RecommendationReason toReason(MemberAnswer basis, List<Member> familyMembers,
                                                             Map<Long, MemberAnswer> answersByMemberId,
                                                             Map<FamilyRole, String> characterImageUrls,
                                                             Long viewerId) {
        Long authorId = basis.getMember().getId();
        FamilyQuestion familyQuestion = basis.getFamilyQuestion();

        List<MissionResDTO.ReasonAnswer> answers = familyMembers.stream()
                .sorted(Comparator.comparing((Member member) -> !member.getId().equals(authorId))
                        .thenComparing(member -> !answersByMemberId.containsKey(member.getId()))
                        .thenComparing(Member::getFamilyRole, Comparator.nullsLast(Comparator.<FamilyRole>naturalOrder()))
                        .thenComparing(Member::getId))
                .map(member -> toReasonAnswer(member, answersByMemberId.get(member.getId()), characterImageUrls, viewerId))
                .toList();

        return MissionResDTO.RecommendationReason.builder()
                .headline(toReasonAnswer(basis.getMember(), basis, characterImageUrls, viewerId))
                .question(familyQuestion.getQuestion().getContent())
                .questionDate(familyQuestion.getQuestionDate())
                .answers(answers)
                .build();
    }

    public static String toSentence(MemberAnswer basis) {
        if (basis == null) {
            return null;
        }

        String nickname = basis.getMember().getNickname();
        if (nickname == null || nickname.isBlank()) {
            return null;
        }
        return nickname + subjectParticle(nickname) + " \"" + shorten(basis.getContent()) + "\"라고 답해서 추천했어요";
    }

    private static MissionResDTO.ReasonAnswer toReasonAnswer(Member member, MemberAnswer answer,
                                                            Map<FamilyRole, String> characterImageUrls, Long viewerId) {
        return MissionResDTO.ReasonAnswer.builder()
                .memberId(member.getId())
                .nickname(member.getNickname())
                .familyRole(member.getFamilyRole())
                .characterImageUrl(member.getFamilyRole() == null ? null : characterImageUrls.get(member.getFamilyRole()))
                .isMe(member.getId().equals(viewerId))
                .isAnswered(answer != null)
                .answer(answer == null ? null : answer.getContent())
                .build();
    }

    private static String subjectParticle(String word) {
        char last = word.charAt(word.length() - 1);
        if (last < '가' || last > '힣') {
            return "가";
        }
        return (last - '가') % 28 == 0 ? "가" : "이";
    }

    private static String shorten(String content) {
        String normalized = content.strip().replaceAll("\\s+", " ");
        if (normalized.codePointCount(0, normalized.length()) <= SENTENCE_QUOTE_MAX_LENGTH) {
            return normalized;
        }
        int end = normalized.offsetByCodePoints(0, SENTENCE_QUOTE_MAX_LENGTH);
        return normalized.substring(0, end).strip() + "…";
    }
}
