package com.kiri.server.domain.member.service;

import com.kiri.server.domain.character.entity.Character;
import com.kiri.server.domain.character.repository.CharacterRepository;
import com.kiri.server.domain.family.entity.Family;
import com.kiri.server.domain.family.exception.FamilyException;
import com.kiri.server.domain.family.exception.code.FamilyErrorCode;
import com.kiri.server.domain.family.repository.FamilyRepository;
import com.kiri.server.domain.member.dto.MemberReqDTO;
import com.kiri.server.domain.member.dto.MemberResDTO;
import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.member.enums.FamilyRole;
import com.kiri.server.domain.member.enums.SocialProvider;
import com.kiri.server.domain.member.event.MemberWithdrawnEvent;
import com.kiri.server.domain.member.exception.code.MemberErrorCode;
import com.kiri.server.domain.member.exception.MemberException;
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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MemberServiceTest {

    @Mock
    private OidcProviderFactory oidcProviderFactory;

    @Mock
    private MemberWriter memberWriter;

    @Mock
    private AbstractOidcProvider oidcProvider;

    @Mock
    private JwtProvider jwtProvider;

    @Mock
    private MemberRepository memberRepository;

    @Mock
    private MemberDeviceRepository memberDeviceRepository;

    @Mock
    private MemberTermRepository memberTermRepository;

    @Mock
    private FamilyRepository familyRepository;

    @Mock
    private HashUtil hashUtil;

    @Mock
    private CharacterRepository characterRepository;

    @Mock
    private ProfanityFilter profanityFilter;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @InjectMocks
    private MemberService memberService;

    @ParameterizedTest
    @MethodSource("socialProviders")
    @DisplayName("소셜 로그인 성공")
    void googleLoginSuccess(SocialProvider socialProvider) {

        MemberReqDTO.Login request = new MemberReqDTO.Login(socialProvider.name(), "mock-id-token", "test-nonce");
        OidcUserInfo userInfo = new OidcUserInfo(socialProvider.name().toLowerCase() + "-user-1", "test@gmail.com");
        MemberResDTO.Login expected = new MemberResDTO.Login("access-token", "refresh-token", false, true);

        given(oidcProviderFactory.getSocialProvider(socialProvider)).willReturn(oidcProvider);
        given(oidcProvider.verify("mock-id-token", "test-nonce")).willReturn(userInfo);
        given(memberWriter.persist(socialProvider, userInfo)).willReturn(expected);

        MemberResDTO.Login result = memberService.login(request);

        assertThat(result).isEqualTo(expected);

        verify(oidcProvider).verify("mock-id-token", "test-nonce");
        verify(memberWriter).persist(socialProvider, userInfo);
    }

    static Stream<SocialProvider> socialProviders() {
        return Stream.of(
                SocialProvider.GOOGLE,
                SocialProvider.KAKAO,
                SocialProvider.APPLE
        );
    }

    @Test
    @DisplayName("지원하지 않는 provider")
    void unsupportedProvider() {

        MemberReqDTO.Login request = new MemberReqDTO.Login("NAVER", "mock-id-token", "test-nonce");

        assertThatThrownBy(() -> memberService.login(request))
                .isInstanceOf(ProjectException.class)
                .extracting(e -> ((ProjectException) e ).getErrorCode())
                .isEqualTo(AuthErrorCode.UNSUPPORTED_PROVIDER);

        verifyNoInteractions(oidcProviderFactory);
        verifyNoInteractions(memberWriter);
    }

    @Test
    @DisplayName("OIDC 토큰 검증 실패")
    void invalidOidcToken() {

        MemberReqDTO.Login request = new MemberReqDTO.Login("GOOGLE", "invalid-token", "test-nonce");

        given(oidcProviderFactory.getSocialProvider(SocialProvider.GOOGLE))
                .willReturn(oidcProvider);

        given(oidcProvider.verify("invalid-token", "test-nonce"))
                .willThrow(new ProjectException(AuthErrorCode.INVALID_PROVIDER_TOKEN));

        assertThatThrownBy(() -> memberService.login(request))
                .isInstanceOf(ProjectException.class)
                .extracting(e -> ((ProjectException) e).getErrorCode())
                .isEqualTo(AuthErrorCode.INVALID_PROVIDER_TOKEN);

        verify(oidcProvider).verify("invalid-token", "test-nonce");

        verifyNoInteractions(memberWriter);
    }

    @Test
    @DisplayName("닉네임 설정 성공")
    void updateNicknameSuccess() {
        Long memberId = 1L;
        String nickname = "nickname";

        MemberReqDTO.Nickname dto = new MemberReqDTO.Nickname(nickname);
        Member member = mock(Member.class);

        when(memberRepository.findByIdForUpdate(memberId)).thenReturn(Optional.of(member));
        when(memberRepository.existsByNickname(nickname)).thenReturn(false);

        MemberResDTO.Nickname response = memberService.updateNickname(memberId, dto);

        assertThat(response).isNotNull();
        assertThat(response.nickname()).isEqualTo(nickname);

        verify(memberRepository).findByIdForUpdate(memberId);
        verify(memberRepository).existsByNickname(nickname);
        verify(member).updateNickname(nickname);
    }

    @Test
    @DisplayName("닉네임 설정 실패 - 존재하지 않는 회원")
    void updateNicknameMemberNotFound() {
        Long memberId = 1L;
        MemberReqDTO.Nickname dto = new MemberReqDTO.Nickname("nickname");

        when(memberRepository.findByIdForUpdate(memberId)).thenReturn(Optional.empty());

        ProjectException exception = assertThrows(ProjectException.class, () -> memberService.updateNickname(memberId, dto));

        assertThat(exception.getErrorCode()).isEqualTo(MemberErrorCode.NOT_FOUND);

        verify(memberRepository).findByIdForUpdate(memberId);
        verify(memberRepository, never()).existsByNickname(anyString());
    }

    @Test
    @DisplayName("닉네임 설정 실패 - 이미 사용 중인 닉네임")
    void updateNicknameDuplicate() {
        Long memberId = 1L;
        String nickname = "nickname";

        MemberReqDTO.Nickname dto = new MemberReqDTO.Nickname(nickname);

        Member member = mock(Member.class);

        when(memberRepository.findByIdForUpdate(memberId)).thenReturn(Optional.of(member));
        when(memberRepository.existsByNickname(nickname)).thenReturn(true);

        ProjectException exception = assertThrows(ProjectException.class, () -> memberService.updateNickname(memberId, dto));

        assertThat(exception.getErrorCode()).isEqualTo(MemberErrorCode.DUPLICATE_NICKNAME);

        verify(memberRepository).findByIdForUpdate(memberId);
        verify(memberRepository).existsByNickname(nickname);
        verify(member, never()).updateNickname(anyString());
    }

    @Test
    @DisplayName("닉네임 설정 실패 - 동시 요청이 중복 검사를 함께 통과해 닉네임 유니크 제약에 막히면 MEMBER409_1")
    void updateNicknameConcurrentDuplicate() {
        Long memberId = 1L;
        String nickname = "nickname";
        Member member = mock(Member.class);

        when(memberRepository.findByIdForUpdate(memberId)).thenReturn(Optional.of(member));
        when(memberRepository.existsByNickname(nickname)).thenReturn(false);
        // 조회 시점엔 없었지만 다른 요청이 먼저 같은 닉네임을 커밋한 상황
        doThrow(uniqueViolation("23505", "uk_member_nickname")).when(memberRepository).flush();

        ProjectException exception = assertThrows(ProjectException.class,
                () -> memberService.updateNickname(memberId, new MemberReqDTO.Nickname(nickname)));

        assertThat(exception.getErrorCode()).isEqualTo(MemberErrorCode.DUPLICATE_NICKNAME);
    }

    @Test
    @DisplayName("닉네임 설정 실패 - 닉네임 유니크 제약이 아닌 무결성 위반은 바꾸지 않고 그대로 던진다")
    void updateNicknameOtherIntegrityViolation() {
        Long memberId = 1L;
        String nickname = "nickname";
        Member member = mock(Member.class);

        when(memberRepository.findByIdForUpdate(memberId)).thenReturn(Optional.of(member));
        when(memberRepository.existsByNickname(nickname)).thenReturn(false);
        doThrow(uniqueViolation("23505", "uk_member_social")).when(memberRepository).flush();

        assertThatThrownBy(() -> memberService.updateNickname(memberId, new MemberReqDTO.Nickname(nickname)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static DataIntegrityViolationException uniqueViolation(String sqlState, String constraint) {
        return new DataIntegrityViolationException("could not execute statement",
                new PSQLException(new ServerErrorMessage(
                        "SERROR\0C" + sqlState + "\0Mduplicate key value violates unique constraint\0n" + constraint + "\0")));
    }

    @Test
    @DisplayName("닉네임 설정 실패 - 금칙어·사칭 표현이 포함된 닉네임")
    void updateNicknameBanned() {
        Long memberId = 1L;
        String nickname = "nickname";

        MemberReqDTO.Nickname dto = new MemberReqDTO.Nickname(nickname);

        Member member = mock(Member.class);

        when(memberRepository.findByIdForUpdate(memberId)).thenReturn(Optional.of(member));
        when(profanityFilter.containsBannedWord(nickname)).thenReturn(true);

        ProjectException exception = assertThrows(ProjectException.class, () -> memberService.updateNickname(memberId, dto));

        assertThat(exception.getErrorCode()).isEqualTo(MemberErrorCode.BANNED_NICKNAME);

        verify(memberRepository).findByIdForUpdate(memberId);
        verify(profanityFilter).containsBannedWord(nickname);
        verify(memberRepository, never()).existsByNickname(anyString());
        verify(member, never()).updateNickname(anyString());
    }

    @Test
    @DisplayName("Refresh Token으로 토큰 재발급 성공")
    void tokenReissueSuccess() {
        Long memberId = 1L;

        String refreshToken = "refresh-token";
        String newAccessToken = "new-access-token";
        String newRefreshToken = "new-refresh-token";

        MemberReqDTO.TokenReissue dto = new MemberReqDTO.TokenReissue(refreshToken);

        Member member = mock(Member.class);
        when(member.getId()).thenReturn(memberId);

        when(jwtProvider.isValid(refreshToken)).thenReturn(true);
        when(jwtProvider.isRefreshToken(refreshToken)).thenReturn(true);
        when(jwtProvider.getMemberIdFromRefreshToken(refreshToken)).thenReturn(memberId);

        when(memberRepository.findByIdForUpdate(memberId)).thenReturn(Optional.of(member));

        when(member.getRefreshTokenHash()).thenReturn("hashed-old-refresh-token");

        when(hashUtil.matches(refreshToken, "hashed-old-refresh-token")).thenReturn(true);

        when(jwtProvider.createAccessToken(memberId)).thenReturn(newAccessToken);
        when(jwtProvider.createRefreshToken(memberId)).thenReturn(newRefreshToken);

        when(hashUtil.hash(newRefreshToken)).thenReturn("hashed-new-refresh-token");

        when(memberTermRepository.areAllRequiredTermsAgreed(memberId)).thenReturn(true);

        MemberResDTO.TokenReissue response = memberService.tokenReissue(dto);

        assertThat(response).isNotNull();
        assertThat(response.accessToken()).isEqualTo(newAccessToken);
        assertThat(response.refreshToken()).isEqualTo(newRefreshToken);
        assertThat(response.termsAgreed()).isTrue();

        verify(jwtProvider).isValid(refreshToken);
        verify(jwtProvider).isRefreshToken(refreshToken);
        verify(jwtProvider).getMemberIdFromRefreshToken(refreshToken);

        verify(memberRepository).findByIdForUpdate(memberId);

        verify(hashUtil).matches(refreshToken, "hashed-old-refresh-token");

        verify(jwtProvider).createAccessToken(memberId);
        verify(jwtProvider).createRefreshToken(memberId);

        verify(hashUtil).hash(newRefreshToken);

        verify(member).updateRefreshTokenToHash("hashed-new-refresh-token");

        verify(memberTermRepository).areAllRequiredTermsAgreed(memberId);
    }

    @Test
    @DisplayName("유효하지 않은 Refresh Token이면 재발급 실패")
    void tokenReissueInvalidToken() {
        String refreshToken = "invalid-refresh-token";

        MemberReqDTO.TokenReissue dto = new MemberReqDTO.TokenReissue(refreshToken);

        when(jwtProvider.isValid(refreshToken)).thenReturn(false);

        assertThatThrownBy(() ->
                memberService.tokenReissue(dto)
        )
                .isInstanceOf(ProjectException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.INVALID_TOKEN);

        verify(jwtProvider).isValid(refreshToken);
        verify(jwtProvider, never()).isRefreshToken(anyString());
        verify(memberRepository, never()).findByIdForUpdate(anyLong());
    }

    @Test
    @DisplayName("Refresh Token이 아닌 토큰이면 재발급 실패")
    void tokenReissueNotRefreshToken() {
        String token = "access-token";

        MemberReqDTO.TokenReissue dto = new MemberReqDTO.TokenReissue(token);

        when(jwtProvider.isValid(token)).thenReturn(true);
        when(jwtProvider.isRefreshToken(token)).thenReturn(false);

        assertThatThrownBy(() ->
                memberService.tokenReissue(dto)
        )
                .isInstanceOf(ProjectException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.INVALID_TOKEN);

        verify(jwtProvider).isValid(token);
        verify(jwtProvider).isRefreshToken(token);
        verify(memberRepository, never()).findByIdForUpdate(anyLong());
    }

    @Test
    @DisplayName("Refresh Token의 회원이 존재하지 않으면 재발급 실패")
    void tokenReissueMemberNotFound() {
        Long memberId = 1L;
        String refreshToken = "refresh-token";

        MemberReqDTO.TokenReissue dto = new MemberReqDTO.TokenReissue(refreshToken);

        when(jwtProvider.isValid(refreshToken)).thenReturn(true);
        when(jwtProvider.isRefreshToken(refreshToken)).thenReturn(true);
        when(jwtProvider.getMemberIdFromRefreshToken(refreshToken)).thenReturn(memberId);

        when(memberRepository.findByIdForUpdate(memberId)).thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                memberService.tokenReissue(dto)
        )
                .isInstanceOf(MemberException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.INVALID_TOKEN);

        verify(memberRepository).findByIdForUpdate(memberId);

        verify(hashUtil, never()).matches(anyString(), anyString());

        verify(jwtProvider, never()).createAccessToken(anyLong());

        verify(jwtProvider, never()).createRefreshToken(anyLong());
    }

    @Test
    @DisplayName("저장된 Refresh Token과 일치하지 않으면 재발급 실패")
    void tokenReissueRefreshTokenMismatch() {
        Long memberId = 1L;

        String refreshToken = "refresh-token";
        String storedHash = "stored-refresh-token-hash";

        MemberReqDTO.TokenReissue dto = new MemberReqDTO.TokenReissue(refreshToken);

        Member member = mock(Member.class);

        when(jwtProvider.isValid(refreshToken)).thenReturn(true);
        when(jwtProvider.isRefreshToken(refreshToken)).thenReturn(true);
        when(jwtProvider.getMemberIdFromRefreshToken(refreshToken)).thenReturn(memberId);

        when(memberRepository.findByIdForUpdate(memberId)).thenReturn(Optional.of(member));

        when(member.getRefreshTokenHash()).thenReturn(storedHash);

        when(hashUtil.matches(refreshToken, storedHash)).thenReturn(false);

        assertThatThrownBy(() ->
                memberService.tokenReissue(dto)
        )
                .isInstanceOf(ProjectException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.INVALID_TOKEN);

        verify(hashUtil).matches(refreshToken, storedHash);

        verify(jwtProvider, never()).createAccessToken(anyLong());
        verify(jwtProvider, never()).createRefreshToken(anyLong());

        verify(member, never()).updateRefreshTokenToHash(anyString());

        verify(memberTermRepository, never()).areAllRequiredTermsAgreed(anyLong());
    }

    @Test
    @DisplayName("가족 역할 설정 성공")
    void updateFamilyRoleSuccess() {
        Long memberId = 1L;
        FamilyRole familyRole = FamilyRole.FATHER;

        MemberReqDTO.SelectFamilyRole dto = new MemberReqDTO.SelectFamilyRole(familyRole);

        Member member = mock(Member.class);

        when(memberRepository.findByIdForUpdate(memberId))
                .thenReturn(Optional.of(member));

        MemberResDTO.SelectFamilyRole response = memberService.selectFamilyRole(memberId, dto);

        assertThat(response).isNotNull();
        assertThat(response.familyRole()).isEqualTo(familyRole);

        verify(memberRepository).findByIdForUpdate(memberId);
        verify(member).updateFamilyRole(familyRole);
    }

    @Test
    @DisplayName("가족 역할 설정 실패 - 존재하지 않는 회원")
    void updateFamilyRoleMemberNotFound() {
        Long memberId = 1L;

        MemberReqDTO.SelectFamilyRole dto =
                new MemberReqDTO.SelectFamilyRole(FamilyRole.FATHER);

        when(memberRepository.findByIdForUpdate(memberId))
                .thenReturn(Optional.empty());

        ProjectException exception = assertThrows(
                ProjectException.class,
                () -> memberService.selectFamilyRole(memberId, dto)
        );

        assertThat(exception.getErrorCode()).isEqualTo(MemberErrorCode.NOT_FOUND);

        verify(memberRepository).findByIdForUpdate(memberId);
    }

    @Test
    @DisplayName("가족 역할 설정 실패 - 가족 내에 이미 같은 엄마·아빠 역할 구성원이 있음")
    void updateFamilyRoleDuplicateInFamily() {
        Long memberId = 1L;
        Long familyId = 10L;

        MemberReqDTO.SelectFamilyRole dto =
                new MemberReqDTO.SelectFamilyRole(FamilyRole.FATHER);

        Family family = Family.builder().id(familyId).build();
        Member member = Member.builder()
                .id(memberId)
                .family(family)
                .familyRole(FamilyRole.SON)
                .build();

        when(memberRepository.findByIdForUpdate(memberId))
                .thenReturn(Optional.of(member));
        when(familyRepository.findByIdForUpdate(familyId))
                .thenReturn(Optional.of(family));
        when(memberRepository.existsByFamilyAndFamilyRoleAndDeletedAtIsNullAndIdNot(family, FamilyRole.FATHER, memberId))
                .thenReturn(true);

        assertThatThrownBy(() -> memberService.selectFamilyRole(memberId, dto))
                .isInstanceOf(FamilyException.class)
                .extracting("errorCode")
                .isEqualTo(FamilyErrorCode.DUPLICATE_FAMILY_ROLE);

        assertThat(member.getFamilyRole()).isEqualTo(FamilyRole.SON);
        verify(familyRepository).findByIdForUpdate(familyId);
    }

    @Test
    @DisplayName("가족 역할 설정 성공 - 가족 내에 같은 엄마·아빠 역할 구성원이 없음")
    void updateFamilyRoleAvailableInFamily() {
        Long memberId = 1L;
        Long familyId = 10L;

        MemberReqDTO.SelectFamilyRole dto =
                new MemberReqDTO.SelectFamilyRole(FamilyRole.MOTHER);

        Family family = Family.builder().id(familyId).build();
        Member member = Member.builder()
                .id(memberId)
                .family(family)
                .build();

        when(memberRepository.findByIdForUpdate(memberId))
                .thenReturn(Optional.of(member));
        when(familyRepository.findByIdForUpdate(familyId))
                .thenReturn(Optional.of(family));
        when(memberRepository.existsByFamilyAndFamilyRoleAndDeletedAtIsNullAndIdNot(family, FamilyRole.MOTHER, memberId))
                .thenReturn(false);

        MemberResDTO.SelectFamilyRole response = memberService.selectFamilyRole(memberId, dto);

        assertThat(response.familyRole()).isEqualTo(FamilyRole.MOTHER);
        assertThat(member.getFamilyRole()).isEqualTo(FamilyRole.MOTHER);
        verify(familyRepository).findByIdForUpdate(familyId);
    }

    @Test
    @DisplayName("가족 역할 설정 성공 - 딸·아들 역할은 가족 내 중복을 검사하지 않음")
    void updateFamilyRoleChildRoleSkipsDuplicateCheck() {
        Long memberId = 1L;

        MemberReqDTO.SelectFamilyRole dto =
                new MemberReqDTO.SelectFamilyRole(FamilyRole.DAUGHTER);

        Family family = Family.builder().id(10L).build();
        Member member = Member.builder()
                .id(memberId)
                .family(family)
                .build();

        when(memberRepository.findByIdForUpdate(memberId))
                .thenReturn(Optional.of(member));

        memberService.selectFamilyRole(memberId, dto);

        assertThat(member.getFamilyRole()).isEqualTo(FamilyRole.DAUGHTER);
        verify(familyRepository, never()).findByIdForUpdate(anyLong());
        verify(memberRepository, never()).existsByFamilyAndFamilyRoleAndDeletedAtIsNullAndIdNot(any(), any(), anyLong());
    }

    @Test
    @DisplayName("로그아웃 성공")
    void logoutSuccess() {
        Long memberId = 1L;

        Member member = mock(Member.class);

        given(memberRepository.findByIdForUpdate(memberId))
                .willReturn(Optional.of(member));

        memberService.logout(memberId);

        verify(memberRepository).findByIdForUpdate(memberId);
        verify(member).deleteRefreshToken();
        verify(memberDeviceRepository).deleteAllByMemberId(memberId);
    }

    @Test
    @DisplayName("로그아웃하려는 회원이 존재하지 않으면 실패")
    void logoutMemberNotFound() {
        Long memberId = 1L;

        given(memberRepository.findByIdForUpdate(memberId))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> memberService.logout(memberId))
                .isInstanceOf(MemberException.class)
                .extracting("errorCode")
                .isEqualTo(MemberErrorCode.NOT_FOUND);

        verify(memberRepository).findByIdForUpdate(memberId);
        verify(memberDeviceRepository, never()).deleteAllByMemberId(anyLong());
    }

    @Test
    @DisplayName("내 정보 조회 성공 - 가족·역할 있음")
    void getMyInfoSuccess() {
        Long memberId = 1L;

        Member member = mock(Member.class);
        Family family = mock(Family.class);
        Character character = mock(Character.class);

        when(memberRepository.findByIdAndDeletedAtIsNull(memberId)).thenReturn(Optional.of(member));
        when(member.getId()).thenReturn(memberId);
        when(member.getNickname()).thenReturn("쥬123");
        when(member.getFamilyRole()).thenReturn(FamilyRole.DAUGHTER);
        when(member.getFamily()).thenReturn(family);
        when(family.getName()).thenReturn("끼리네 가족");
        when(characterRepository.findByRole(FamilyRole.DAUGHTER)).thenReturn(Optional.of(character));
        when(character.getImageUrl()).thenReturn("https://cdn.kiri.app/characters/daughter.png");

        MemberResDTO.MyInfo response = memberService.getMyInfo(memberId);

        assertThat(response.memberId()).isEqualTo(memberId);
        assertThat(response.nickname()).isEqualTo("쥬123");
        assertThat(response.familyRole()).isEqualTo(FamilyRole.DAUGHTER);
        assertThat(response.characterImageUrl()).isEqualTo("https://cdn.kiri.app/characters/daughter.png");
        assertThat(response.familyName()).isEqualTo("끼리네 가족");

        verify(memberRepository).findByIdAndDeletedAtIsNull(memberId);
        verify(characterRepository).findByRole(FamilyRole.DAUGHTER);
    }

    @Test
    @DisplayName("내 정보 조회 - 역할 미설정 시 familyRole·characterImageUrl null")
    void getMyInfoRoleNotSet() {
        Long memberId = 1L;

        Member member = mock(Member.class);

        when(memberRepository.findByIdAndDeletedAtIsNull(memberId)).thenReturn(Optional.of(member));
        when(member.getFamilyRole()).thenReturn(null);
        when(member.getFamily()).thenReturn(null);

        MemberResDTO.MyInfo response = memberService.getMyInfo(memberId);

        assertThat(response.familyRole()).isNull();
        assertThat(response.characterImageUrl()).isNull();

        verify(characterRepository, never()).findByRole(any());
    }

    @Test
    @DisplayName("내 정보 조회 - 가족 미소속 시 familyName null")
    void getMyInfoNoFamily() {
        Long memberId = 1L;

        Member member = mock(Member.class);
        Character character = mock(Character.class);

        when(memberRepository.findByIdAndDeletedAtIsNull(memberId)).thenReturn(Optional.of(member));
        when(member.getFamilyRole()).thenReturn(FamilyRole.SON);
        when(member.getFamily()).thenReturn(null);
        when(characterRepository.findByRole(FamilyRole.SON)).thenReturn(Optional.of(character));
        when(character.getImageUrl()).thenReturn("https://cdn.kiri.app/characters/son.png");

        MemberResDTO.MyInfo response = memberService.getMyInfo(memberId);

        assertThat(response.familyName()).isNull();
        assertThat(response.characterImageUrl()).isEqualTo("https://cdn.kiri.app/characters/son.png");
    }

    @Test
    @DisplayName("내 정보 조회 실패 - 존재하지 않는 회원")
    void getMyInfoMemberNotFound() {
        Long memberId = 1L;

        when(memberRepository.findByIdAndDeletedAtIsNull(memberId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> memberService.getMyInfo(memberId))
                .isInstanceOf(MemberException.class)
                .extracting("errorCode")
                .isEqualTo(MemberErrorCode.NOT_FOUND);

        verify(memberRepository).findByIdAndDeletedAtIsNull(memberId);
        verify(characterRepository, never()).findByRole(any());
    }

    @Test
    @DisplayName("가족공간 생성자가 탈퇴하면 가장 먼저 참여한 활성 구성원에게 소유권을 넘기고 가족공간은 유지한다.")
    void withdrawOwnerTransfersOwnership() {
        Member owner = Member.builder().id(1L).nickname("아빠").build();
        Member next = Member.builder().id(2L).nickname("엄마").build();
        Family family = Family.builder().id(10L).name("우리집").owner(owner).inviteCode("ABC123").build();
        owner.joinFamily(family);
        next.joinFamily(family);

        given(memberRepository.findByIdForUpdate(1L)).willReturn(Optional.of(owner));
        given(familyRepository.findByIdForUpdate(10L)).willReturn(Optional.of(family));
        given(memberRepository.findFirstByFamilyAndDeletedAtIsNullAndIdNotOrderByFamilyJoinedAtAsc(family, 1L))
                .willReturn(Optional.of(next));

        memberService.withdraw(1L);

        assertThat(family.getOwner()).isSameAs(next);
        assertThat(family.getDeletedAt()).isNull();
        assertThat(family.getInviteCode()).isEqualTo("ABC123");
        assertThat(owner.isWithdrawn()).isTrue();
        verify(applicationEventPublisher).publishEvent(new MemberWithdrawnEvent(1L));
    }

    @Test
    @DisplayName("마지막 구성원이 탈퇴하면 가족공간을 종료하고 초대 정보를 지운다.")
    void withdrawLastMemberClosesFamily() {
        Member owner = Member.builder().id(1L).nickname("아빠").build();
        Family family = Family.builder().id(10L).name("우리집").owner(owner)
                .inviteCode("ABC123").inviteToken("token").build();
        owner.joinFamily(family);

        given(memberRepository.findByIdForUpdate(1L)).willReturn(Optional.of(owner));
        given(familyRepository.findByIdForUpdate(10L)).willReturn(Optional.of(family));
        given(memberRepository.findFirstByFamilyAndDeletedAtIsNullAndIdNotOrderByFamilyJoinedAtAsc(family, 1L))
                .willReturn(Optional.empty());

        memberService.withdraw(1L);

        assertThat(family.getDeletedAt()).isNotNull();
        assertThat(family.getInviteCode()).isNull();
        assertThat(family.getInviteToken()).isNull();
        assertThat(family.getOwner()).isSameAs(owner);
        assertThat(owner.isWithdrawn()).isTrue();
        verify(applicationEventPublisher).publishEvent(new MemberWithdrawnEvent(1L));
    }

    @Test
    @DisplayName("생성자가 아닌 구성원이 탈퇴하면 소유권과 가족공간을 바꾸지 않는다.")
    void withdrawNonOwnerKeepsFamily() {
        Member owner = Member.builder().id(1L).nickname("아빠").build();
        Member member = Member.builder().id(2L).nickname("엄마").build();
        Family family = Family.builder().id(10L).name("우리집").owner(owner).build();
        owner.joinFamily(family);
        member.joinFamily(family);

        given(memberRepository.findByIdForUpdate(2L)).willReturn(Optional.of(member));
        given(familyRepository.findByIdForUpdate(10L)).willReturn(Optional.of(family));

        memberService.withdraw(2L);

        assertThat(family.getOwner()).isSameAs(owner);
        assertThat(family.getDeletedAt()).isNull();
        assertThat(member.isWithdrawn()).isTrue();
        verify(familyRepository).findByIdForUpdate(10L);
        verify(memberRepository, never()).findFirstByFamilyAndDeletedAtIsNullAndIdNotOrderByFamilyJoinedAtAsc(any(), any());
    }

    @Test
    @DisplayName("가족 행 잠금 후 다시 읽은 상태에서 자신이 소유자가 되었다면 남은 구성원이 없을 때 가족공간을 종료한다.")
    void withdrawUsesLockedFamilyState() {
        Member formerOwner = Member.builder().id(1L).nickname("아빠").build();
        Member member = Member.builder().id(2L).nickname("엄마").build();
        Family staleFamily = Family.builder().id(10L).name("우리집").owner(formerOwner).build();
        Family lockedFamily = Family.builder().id(10L).name("우리집").owner(member)
                .inviteCode("ABC123").inviteToken("token").build();
        member.joinFamily(staleFamily);

        given(memberRepository.findByIdForUpdate(2L)).willReturn(Optional.of(member));
        given(familyRepository.findByIdForUpdate(10L)).willReturn(Optional.of(lockedFamily));
        given(memberRepository.findFirstByFamilyAndDeletedAtIsNullAndIdNotOrderByFamilyJoinedAtAsc(lockedFamily, 2L))
                .willReturn(Optional.empty());

        memberService.withdraw(2L);

        assertThat(lockedFamily.getDeletedAt()).isNotNull();
        assertThat(lockedFamily.getInviteCode()).isNull();
        assertThat(member.isWithdrawn()).isTrue();
    }

    @Test
    @DisplayName("가족이 없는 회원은 가족 행을 잠그지 않고 탈퇴한다.")
    void withdrawWithoutFamilySkipsFamilyLock() {
        Member member = Member.builder().id(1L).nickname("아빠").build();

        given(memberRepository.findByIdForUpdate(1L)).willReturn(Optional.of(member));

        memberService.withdraw(1L);

        assertThat(member.isWithdrawn()).isTrue();
        verifyNoInteractions(familyRepository);
    }
}
