package com.kiri.server.domain.family.service;

import com.kiri.server.domain.character.entity.Character;
import com.kiri.server.domain.character.repository.CharacterRepository;
import com.kiri.server.domain.family.config.FamilyInviteProperties;
import com.kiri.server.domain.family.converter.FamilyConverter;
import com.kiri.server.domain.family.dto.FamilyReqDTO;
import com.kiri.server.domain.family.dto.FamilyResDTO;
import com.kiri.server.domain.family.entity.Family;
import com.kiri.server.domain.family.event.FamilyCreatedEvent;
import com.kiri.server.domain.family.exception.FamilyException;
import com.kiri.server.domain.family.exception.code.FamilyErrorCode;
import com.kiri.server.domain.family.repository.FamilyRepository;
import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.member.enums.FamilyRole;
import com.kiri.server.domain.member.exception.MemberException;
import com.kiri.server.domain.member.exception.code.MemberErrorCode;
import com.kiri.server.domain.member.repository.MemberRepository;
import com.kiri.server.global.apiPayload.exception.ProjectException;
import com.kiri.server.global.profanity.ProfanityFilter;
import com.kiri.server.global.util.UniqueConstraintUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class FamilyService {

    private final FamilyRepository familyRepository;
    private final MemberRepository memberRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final CharacterRepository characterRepository;
    private final FamilyInviteProperties familyInviteProperties;
    private final ProfanityFilter profanityFilter;

    @Transactional
    public FamilyResDTO.Create createFamily(Long memberId, FamilyReqDTO.Name dto) {
        Member member = memberRepository.findByIdForUpdate(memberId)
                .orElseThrow(() -> new ProjectException(MemberErrorCode.NOT_FOUND));

        if (member.getFamily() != null) {
            throw new FamilyException(FamilyErrorCode.ALREADY_JOINED);
        }

        // 금칙어·운영자 사칭 표현 검증
        if (profanityFilter.containsBannedWord(dto.name())) {
            throw new FamilyException(FamilyErrorCode.BANNED_NAME);
        }

        if (familyRepository.existsByName(dto.name())) {
            throw new ProjectException(FamilyErrorCode.DUPLICATE_NAME);
        }

        String inviteCode = generateInviteCode();
        String inviteToken = generateInviteToken();
        LocalDateTime inviteExpiresAt = LocalDateTime.now().plusDays(7);

        Family family = FamilyConverter.toFamily(dto.name(), member, inviteCode, inviteToken, inviteExpiresAt);

        // 동시 요청이 중복 검사를 함께 통과하면 uk_family_name이 막으므로 409로 변환
        try {
            familyRepository.saveAndFlush(family);
        } catch (DataIntegrityViolationException e) {
            if (UniqueConstraintUtil.isViolated(e, "uk_family_name")) {
                throw new ProjectException(FamilyErrorCode.DUPLICATE_NAME);
            }
            throw e;
        }

        member.joinFamily(family);

        eventPublisher.publishEvent(new FamilyCreatedEvent(family.getId()));

        String inviteUrl = generateInviteUrl(inviteToken);

        return FamilyConverter.toCreateResponse(family, inviteUrl);
    }

    @Transactional
    public FamilyResDTO.Invite regenerateInvite(Long memberId, Long familyId) {

        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new MemberException(MemberErrorCode.NOT_FOUND));

        Family family = familyRepository.findByIdForUpdate(familyId)
                .filter(found -> found.getDeletedAt() == null)
                .orElseThrow(() -> new FamilyException(FamilyErrorCode.NOT_FOUND));

        if (member.getFamily() == null || !family.getId().equals(member.getFamily().getId())) {
            throw new ProjectException(FamilyErrorCode.FORBIDDEN);
        }

        String inviteCode = generateInviteCode();
        String inviteToken = generateInviteToken();
        LocalDateTime inviteExpiresAt = LocalDateTime.now().plusDays(7);

        family.renewInvite(inviteCode, inviteToken, inviteExpiresAt);

        String inviteUrl = generateInviteUrl(inviteToken);

        return FamilyConverter.toInviteResponse(family, inviteUrl);
    }

    @Transactional
    public void deleteInvite(Long memberId, Long familyId) {

        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new MemberException(MemberErrorCode.NOT_FOUND));

        Family family = familyRepository.findByIdForUpdate(familyId)
                .filter(found -> found.getDeletedAt() == null)
                .orElseThrow(() -> new FamilyException(FamilyErrorCode.NOT_FOUND));

        if (member.getFamily() == null || !family.getId().equals(member.getFamily().getId())) {
            throw new ProjectException(FamilyErrorCode.FORBIDDEN);
        }

        family.clearInviteInfo();
    }

    @Transactional(readOnly = true)
    public FamilyResDTO.Invite getInvite(Long memberId, Long familyId) {
        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new MemberException(MemberErrorCode.NOT_FOUND));

        Family family = familyRepository.findById(familyId)
                .orElseThrow(() -> new FamilyException(FamilyErrorCode.NOT_FOUND));

        if (member.getFamily() == null || !family.getId().equals(member.getFamily().getId())) {
            throw new ProjectException(FamilyErrorCode.FORBIDDEN);
        }

        if (family.getInviteCode() == null || family.getInviteToken() == null || family.getInviteExpiresAt() == null) {
            return null;
        }

        String inviteUrl = generateInviteUrl(family.getInviteToken());

        return FamilyConverter.toInviteResponse(family, inviteUrl);
    }

    private String generateInviteCode() {

        String characters = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
        SecureRandom random = new SecureRandom();
        String code;

        do {
            StringBuilder builder = new StringBuilder(6);

            for (int i = 0; i < 6; i++) {
                builder.append(characters.charAt(random.nextInt(characters.length())));
            }

            code = builder.toString();

        } while (familyRepository.existsByInviteCode(code));

        return code;
    }

    private String generateInviteToken() {
        return UUID.randomUUID()
                .toString()
                .replace("-", "");
    }

    private String generateInviteUrl(String inviteToken) {
        return familyInviteProperties.baseUrl() + "/" + inviteToken;
    }

    @Transactional
    public FamilyResDTO.UpdateName updateFamilyName(Long memberId, Long familyId, FamilyReqDTO.Name request) {
        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new MemberException(MemberErrorCode.NOT_FOUND));

        Family family = familyRepository.findByIdForUpdate(familyId)
                .filter(found -> found.getDeletedAt() == null)
                .orElseThrow(() -> new FamilyException(FamilyErrorCode.NOT_FOUND));

        if (family.getOwner() == null || !family.getOwner().getId().equals(member.getId())) {
            throw new FamilyException(FamilyErrorCode.FORBIDDEN);
        }

        String normalizedName = request.name();

        if (family.getName().equals(normalizedName)) {
            return FamilyConverter.toUpdateNameResponse(family);
        }

        // 금칙어·운영자 사칭 표현 검증
        if (profanityFilter.containsBannedWord(normalizedName)) {
            throw new FamilyException(FamilyErrorCode.BANNED_NAME);
        }

        if (familyRepository.existsByName(normalizedName)) {
            throw new FamilyException(FamilyErrorCode.DUPLICATE_NAME);
        }

        // 동시 요청이 중복 검사를 함께 통과하면 uk_family_name이 막으므로, 커밋 전에 flush해 여기서 409로 변환
        try {
            family.updateName(normalizedName);
            familyRepository.flush();
        } catch (DataIntegrityViolationException e) {
            if (UniqueConstraintUtil.isViolated(e, "uk_family_name")) {
                throw new FamilyException(FamilyErrorCode.DUPLICATE_NAME);
            }
            throw e;
        }

        return FamilyConverter.toUpdateNameResponse(family);
    }

    @Transactional
    public FamilyResDTO.UpdateAddress updateFamilyAddress(Long memberId, Long familyId, FamilyReqDTO.UpdateAddress request) {
        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new MemberException(MemberErrorCode.NOT_FOUND));

        Family family = familyRepository.findByIdForUpdate(familyId)
                .filter(found -> found.getDeletedAt() == null)
                .orElseThrow(() -> new FamilyException(FamilyErrorCode.NOT_FOUND));

        if (member.getFamily() == null || !family.getId().equals(member.getFamily().getId())) {
            throw new FamilyException(FamilyErrorCode.FORBIDDEN);
        }

        family.updateAddress(request.postalCode(), request.address(), request.detailAddress(), request.regionCode(), request.latitude(), request.longitude());

        return FamilyConverter.toUpdateAddressResponse(family);
    }

    @Transactional(readOnly = true)
    public FamilyResDTO.Id getFamilyId(Long memberId) {
        Family family = familyRepository.findByMemberId(memberId)
                .orElseThrow(() -> new FamilyException(FamilyErrorCode.NOT_FOUND));

        return FamilyConverter.toId(family);
    }

    @Transactional
    public FamilyResDTO.Join joinFamily(Long memberId, FamilyReqDTO.Join request) {

        Member member = memberRepository.findByIdForUpdate(memberId).orElseThrow(() -> new MemberException(MemberErrorCode.NOT_FOUND));

        if (member.getFamily() != null) {
            throw new FamilyException(FamilyErrorCode.ALREADY_JOINED);
        }

        Family family = familyRepository.findByInviteCodeForUpdate(request.inviteCode())
                .filter(f -> f.getDeletedAt() == null)
                .orElseThrow(() -> new FamilyException(FamilyErrorCode.INVALID_INVITE_CODE));

        if (family.getInviteExpiresAt() == null || !LocalDateTime.now().isBefore(family.getInviteExpiresAt())) {
            throw new FamilyException(FamilyErrorCode.EXPIRED_INVITE_CODE);
        }

        validateFamilyRoleAvailable(family, member);

        member.joinFamily(family);

        return FamilyConverter.toJoinResponse(family);
    }

    @Transactional(readOnly = true)
    public FamilyResDTO.InviteTokenInfo getInviteTokenInfo(String inviteToken) {
        Family family = familyRepository.findByInviteToken(inviteToken).orElseThrow(() -> new FamilyException(FamilyErrorCode.INVALID_INVITE_TOKEN));

        if (family.getInviteExpiresAt() == null || !LocalDateTime.now().isBefore(family.getInviteExpiresAt())) {
            throw new FamilyException(FamilyErrorCode.EXPIRED_INVITE_TOKEN);
        }

        return FamilyConverter.toInviteTokenInfoResponse(family);
    }

    @Transactional
    public FamilyResDTO.Join joinFamilyByToken(Long memberId, String inviteToken) {
        Member member = memberRepository.findByIdForUpdate(memberId).orElseThrow(() -> new MemberException(MemberErrorCode.NOT_FOUND));

        if (member.getFamily() != null) {
            throw new FamilyException(FamilyErrorCode.ALREADY_JOINED);
        }

        Family family = familyRepository.findByInviteTokenForUpdate(inviteToken)
                .filter(f -> f.getDeletedAt() == null)
                .orElseThrow(() -> new FamilyException(FamilyErrorCode.INVALID_INVITE_TOKEN));

        if (family.getInviteExpiresAt() == null || !LocalDateTime.now().isBefore(family.getInviteExpiresAt())) {
            throw new FamilyException(FamilyErrorCode.EXPIRED_INVITE_TOKEN);
        }

        validateFamilyRoleAvailable(family, member);

        member.joinFamily(family);

        return FamilyConverter.toJoinResponse(family);
    }

    private void validateFamilyRoleAvailable(Family family, Member member) {
        FamilyRole familyRole = member.getFamilyRole();

        if (familyRole == null || !familyRole.isUniqueInFamily()) {
            return;
        }

        if (memberRepository.existsByFamilyAndFamilyRoleAndDeletedAtIsNullAndIdNot(family, familyRole, member.getId())) {
            throw new FamilyException(FamilyErrorCode.DUPLICATE_FAMILY_ROLE);
        }
    }

    @Transactional(readOnly = true)
    public FamilyResDTO.FamilyInfo getFamilyInfo(Long memberId, Long familyId) {
        Member member = memberRepository.findById(memberId).orElseThrow(() -> new MemberException(MemberErrorCode.NOT_FOUND));

        Family family = familyRepository.findById(familyId).orElseThrow(() -> new FamilyException(FamilyErrorCode.NOT_FOUND));

        if (member.getFamily() == null || !family.getId().equals(member.getFamily().getId())) {
            throw new FamilyException(FamilyErrorCode.FORBIDDEN);
        }

        Map<FamilyRole, Character> characterMap = characterRepository.findAll().stream().collect(Collectors.toMap(Character::getRole, Function.identity()));

        List<FamilyResDTO.FamilyMemberInfo> members =
                memberRepository.findAllByFamilyAndDeletedAtIsNull(family)
                        .stream()
                        .map(familyMember -> {
                            Character character = characterMap.get(familyMember.getFamilyRole());
                            String characterImageUrl = character == null ? null : character.getImageUrl();
                            return FamilyConverter.toFamilyMemberInfo(familyMember, characterImageUrl);
                        })
                        .toList();

        return FamilyConverter.toFamilyInfoResponse(family, members);
    }

    @Transactional(readOnly = true)
    public FamilyResDTO.Address getFamilyAddress(Long memberId, Long familyId) {
        Member member = memberRepository.findById(memberId).orElseThrow(() -> new MemberException(MemberErrorCode.NOT_FOUND));

        Family family = familyRepository.findById(familyId).orElseThrow(() -> new FamilyException(FamilyErrorCode.NOT_FOUND));

        if (member.getFamily() == null || !family.getId().equals(member.getFamily().getId())) {
            throw new FamilyException(FamilyErrorCode.FORBIDDEN);
        }

        return FamilyConverter.toAddressResponse(family);
    }
}
