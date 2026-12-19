package com.kiri.server.domain.member.service;

import com.kiri.server.domain.character.entity.Character;
import com.kiri.server.domain.character.repository.CharacterRepository;
import com.kiri.server.domain.family.entity.Family;
import com.kiri.server.domain.family.exception.FamilyException;
import com.kiri.server.domain.family.exception.code.FamilyErrorCode;
import com.kiri.server.domain.family.repository.FamilyRepository;
import com.kiri.server.domain.member.converter.MemberConverter;
import com.kiri.server.domain.member.enums.FamilyRole;
import com.kiri.server.domain.member.dto.MemberReqDTO;
import com.kiri.server.domain.member.dto.MemberResDTO;
import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.member.enums.SocialProvider;
import com.kiri.server.domain.member.event.MemberWithdrawnEvent;
import com.kiri.server.domain.member.exception.MemberException;
import com.kiri.server.domain.member.exception.code.MemberErrorCode;
import com.kiri.server.domain.member.oauth.AbstractOidcProvider;
import com.kiri.server.domain.member.oauth.OidcProviderFactory;
import com.kiri.server.domain.member.oauth.OidcUserInfo;
import com.kiri.server.domain.member.repository.MemberDeviceRepository;
import com.kiri.server.domain.member.repository.MemberRepository;
import com.kiri.server.domain.term.repository.MemberTermRepository;
import com.kiri.server.global.apiPayload.code.AuthErrorCode;
import com.kiri.server.global.apiPayload.exception.ProjectException;
import com.kiri.server.global.profanity.ProfanityFilter;
import com.kiri.server.global.security.jwt.JwtProvider;
import com.kiri.server.global.util.HashUtil;
import com.kiri.server.global.util.UniqueConstraintUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class MemberService {

    private final MemberRepository memberRepository;
    private final MemberDeviceRepository memberDeviceRepository;
    private final FamilyRepository familyRepository;
    private final MemberTermRepository memberTermRepository;
    private final CharacterRepository characterRepository;
    private final OidcProviderFactory oidcProviderFactory;
    private final MemberWriter memberWriter;
    private final JwtProvider jwtProvider;
    private final HashUtil hashUtil;
    private final ProfanityFilter profanityFilter;
    private final ApplicationEventPublisher applicationEventPublisher;

    public MemberResDTO.Login login(MemberReqDTO.Login dto) {

        SocialProvider socialProvider;

        try {
            socialProvider = SocialProvider.valueOf(dto.socialProvider());
        } catch (IllegalArgumentException e) {
            throw new ProjectException(AuthErrorCode.UNSUPPORTED_PROVIDER, e);
        }

        AbstractOidcProvider oidcProvider = oidcProviderFactory.getSocialProvider(socialProvider);
        OidcUserInfo oidcUserInfo = oidcProvider.verify(dto.socialProviderToken(), dto.nonce());

        // DB에 회원 저장
        MemberResDTO.Login result = memberWriter.persist(socialProvider, oidcUserInfo);

        log.info("로그인 성공. provider={}, isNewUser={}", socialProvider, result.isNewUser());

        return result;
    }

    @Transactional
    public MemberResDTO.Nickname updateNickname(Long memberId, MemberReqDTO.Nickname dto) {
        Member member = memberRepository.findByIdForUpdate(memberId)
                .orElseThrow(() -> new MemberException(MemberErrorCode.NOT_FOUND));

        String nickname = dto.nickname();

        // 금칙어·운영자 사칭 표현 검증
        if (profanityFilter.containsBannedWord(nickname)) {
            throw new MemberException(MemberErrorCode.BANNED_NICKNAME);
        }

        if (memberRepository.existsByNickname(nickname)) {
            throw new ProjectException(MemberErrorCode.DUPLICATE_NICKNAME);
        }

        // 동시 요청이 중복 검사를 함께 통과하면 uk_member_nickname이 막으므로, 커밋 전에 flush해 여기서 409로 변환
        try {
            member.updateNickname(nickname);
            memberRepository.flush();
        } catch (DataIntegrityViolationException e) {
            if (UniqueConstraintUtil.isViolated(e, "uk_member_nickname")) {
                throw new ProjectException(MemberErrorCode.DUPLICATE_NICKNAME);
            }
            throw e;
        }

        return MemberConverter.toNicknameResponse(nickname);
    }

    @Transactional
    public MemberResDTO.TokenReissue tokenReissue(MemberReqDTO.TokenReissue dto) {
        String refreshToken = dto.refreshToken();

        if (!jwtProvider.isValid(refreshToken) || !jwtProvider.isRefreshToken(refreshToken)) {
            throw new ProjectException(AuthErrorCode.INVALID_TOKEN);
        }

        Long memberId = jwtProvider.getMemberIdFromRefreshToken(refreshToken);
        Member member = memberRepository.findByIdForUpdate(memberId)
                .orElseThrow(() -> new MemberException(AuthErrorCode.INVALID_TOKEN));

        if (!hashUtil.matches(refreshToken, member.getRefreshTokenHash())) {
            throw new ProjectException(AuthErrorCode.INVALID_TOKEN);
        }

        String newAccessToken = jwtProvider.createAccessToken(memberId);
        String newRefreshToken = jwtProvider.createRefreshToken(memberId);
        member.updateRefreshTokenToHash(hashUtil.hash(newRefreshToken));

        boolean termsAgreed = memberTermRepository.areAllRequiredTermsAgreed(member.getId());

        return MemberConverter.toTokenReissueResponse(newAccessToken, newRefreshToken, termsAgreed);
    }

    @Transactional
    public MemberResDTO.SelectFamilyRole selectFamilyRole(Long memberId, MemberReqDTO.SelectFamilyRole dto) {
        Member member = memberRepository.findByIdForUpdate(memberId)
                .orElseThrow(() -> new MemberException(MemberErrorCode.NOT_FOUND));

        FamilyRole familyRole = dto.familyRole();

        if (member.getFamily() != null && familyRole.isUniqueInFamily()) {
            Family family = familyRepository.findByIdForUpdate(member.getFamily().getId())
                    .orElseThrow(() -> new FamilyException(FamilyErrorCode.NOT_FOUND));

            if (memberRepository.existsByFamilyAndFamilyRoleAndDeletedAtIsNullAndIdNot(family, familyRole, member.getId())) {
                throw new FamilyException(FamilyErrorCode.DUPLICATE_FAMILY_ROLE);
            }
        }

        member.updateFamilyRole(familyRole);

        return MemberConverter.toFamilyRoleResponse(familyRole);
    }

    @Transactional
    public void logout(Long memberId) {
        Member member = memberRepository.findByIdForUpdate(memberId)
                .orElseThrow(() -> new MemberException(MemberErrorCode.NOT_FOUND));
        member.deleteRefreshToken();
        memberDeviceRepository.deleteAllByMemberId(memberId);
    }

    @Transactional
    public void withdraw(Long memberId) {
        Member member = memberRepository.findByIdForUpdate(memberId)
                .orElseThrow(() -> new MemberException(MemberErrorCode.NOT_FOUND));

        if (member.isWithdrawn()) {
            throw new ProjectException(MemberErrorCode.ALREADY_WITHDRAWN);
        }

        Family family = member.getFamily() == null ? null
                : familyRepository.findByIdForUpdate(member.getFamily().getId())
                        .orElseThrow(() -> new FamilyException(FamilyErrorCode.NOT_FOUND));

        if (family != null && family.isOwner(member)) {

            Member nextOwner = memberRepository.findFirstByFamilyAndDeletedAtIsNullAndIdNotOrderByFamilyJoinedAtAsc(family, memberId).orElse(null);

            if (nextOwner != null) {
                family.changeOwner(nextOwner);
            } else {
                family.delete();
            }
        }

        member.withdraw();
        applicationEventPublisher.publishEvent(new MemberWithdrawnEvent(memberId));
    }

    @Transactional(readOnly = true)
    public MemberResDTO.MyInfo getMyInfo(Long memberId) {
        Member member = memberRepository.findByIdAndDeletedAtIsNull(memberId)
                .orElseThrow(() -> new MemberException(MemberErrorCode.NOT_FOUND));

        String characterImageUrl = resolveCharacterImageUrl(member.getFamilyRole());

        return MemberConverter.toMyInfo(member, characterImageUrl, member.getFamily());
    }

    private String resolveCharacterImageUrl(FamilyRole familyRole) {
        if (familyRole == null) {
            return null;
        }

        return characterRepository.findByRole(familyRole)
                .map(Character::getImageUrl)
                .orElse(null);
    }
}
