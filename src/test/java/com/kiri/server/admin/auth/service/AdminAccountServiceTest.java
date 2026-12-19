package com.kiri.server.admin.auth.service;

import com.kiri.server.admin.audit.service.AdminAuditLogger;
import com.kiri.server.admin.auth.dto.AdminAuthDTO;
import com.kiri.server.admin.auth.entity.Admin;
import com.kiri.server.admin.auth.repository.AdminRepository;
import com.kiri.server.admin.common.AdminErrorCode;
import com.kiri.server.admin.common.AdminException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class AdminAccountServiceTest {

    private static final Long ACTOR_ID = 1L;
    private static final AdminAuthDTO.CreateAdminRequest REQUEST =
            new AdminAuthDTO.CreateAdminRequest("new-admin", "password123!", "새 관리자");

    @Mock
    private AdminRepository adminRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private AdminAuditLogger adminAuditLogger;

    @InjectMocks
    private AdminAccountService adminAccountService;

    @Test
    @DisplayName("이미 사용 중인 아이디면 ADMIN409_1 예외가 발생한다.")
    void create_duplicateLoginId() {
        given(adminRepository.existsByLoginId("new-admin")).willReturn(true);

        assertThatThrownBy(() -> adminAccountService.create(ACTOR_ID, REQUEST))
                .isInstanceOf(AdminException.class)
                .extracting("errorCode")
                .isEqualTo(AdminErrorCode.DUPLICATE_LOGIN_ID);

        verify(adminRepository, never()).saveAndFlush(any(Admin.class));
    }

    @Test
    @DisplayName("동시 요청이 중복 검사를 함께 통과해 아이디 유니크 제약에 막히면 ADMIN409_1 예외가 발생한다.")
    void create_concurrentDuplicateLoginId() {
        given(adminRepository.existsByLoginId("new-admin")).willReturn(false);
        given(passwordEncoder.encode(anyString())).willReturn("hash");
        // 조회 시점엔 없었지만 다른 요청이 먼저 같은 아이디를 커밋한 상황
        given(adminRepository.saveAndFlush(any(Admin.class))).willThrow(uniqueViolation("uk_admin_login_id"));

        assertThatThrownBy(() -> adminAccountService.create(ACTOR_ID, REQUEST))
                .isInstanceOf(AdminException.class)
                .extracting("errorCode")
                .isEqualTo(AdminErrorCode.DUPLICATE_LOGIN_ID);

        verifyNoInteractions(adminAuditLogger);
    }

    @Test
    @DisplayName("아이디 유니크 제약이 아닌 무결성 위반은 바꾸지 않고 그대로 던진다.")
    void create_otherIntegrityViolation() {
        given(adminRepository.existsByLoginId("new-admin")).willReturn(false);
        given(passwordEncoder.encode(anyString())).willReturn("hash");
        given(adminRepository.saveAndFlush(any(Admin.class))).willThrow(uniqueViolation("admin_pkey"));

        assertThatThrownBy(() -> adminAccountService.create(ACTOR_ID, REQUEST))
                .isInstanceOf(DataIntegrityViolationException.class);

        verifyNoInteractions(adminAuditLogger);
    }

    private static DataIntegrityViolationException uniqueViolation(String constraint) {
        return new DataIntegrityViolationException("could not execute statement",
                new PSQLException(new ServerErrorMessage(
                        "SERROR\0C23505\0Mduplicate key value violates unique constraint\0n" + constraint + "\0")));
    }
}
