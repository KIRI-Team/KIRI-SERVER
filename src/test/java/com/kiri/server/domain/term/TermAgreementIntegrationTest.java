package com.kiri.server.domain.term;

import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.member.repository.MemberRepository;
import com.kiri.server.domain.term.dto.TermReqDTO;
import com.kiri.server.domain.term.entity.Term;
import com.kiri.server.domain.term.repository.TermRepository;
import com.kiri.server.domain.term.service.TermService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

// 약관 동의 저장·갱신 규칙이 upsert 쿼리 안에 있으므로 실제 DB로 검증한다.
@SpringBootTest
@Transactional
class TermAgreementIntegrationTest {

    private static final LocalDateTime PAST = LocalDateTime.of(2026, 1, 1, 9, 0);

    @Autowired
    private TermService termService;

    @Autowired
    private TermRepository termRepository;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    private Member member;
    private List<Term> terms;
    private Term optionalTerm;

    @BeforeEach
    void setUp() {
        member = memberRepository.save(Member.builder().nickname("약관회원").build());
        terms = termRepository.findAllByOrderByIdAsc();
        optionalTerm = terms.stream()
                .filter(term -> !term.getIsRequired())
                .findFirst()
                .orElseThrow();
    }

    @Test
    @DisplayName("처음 동의하면 약관마다 현재 버전과 동의일자로 저장한다.")
    void agree_first_insertsRows() {
        termService.agree(member.getId(), agreeAll(true));

        List<Map<String, Object>> rows = rows();
        assertThat(rows).hasSize(terms.size());
        assertThat(rows).allSatisfy(row -> {
            assertThat(row.get("agreed_at")).isNotNull();
            assertThat(row.get("term_version")).isEqualTo(1);
            assertThat(row.get("updated_at")).isNull();
        });
    }

    @Test
    @DisplayName("같은 버전에 다시 동의하면 최초 동의일자를 유지하고 갱신하지 않는다.")
    void agree_sameVersionAgain_keepsAgreedAt() {
        termService.agree(member.getId(), agreeAll(true));
        jdbcTemplate.update("UPDATE member_term SET agreed_at = ? WHERE member_id = ?",
                Timestamp.valueOf(PAST), member.getId());

        termService.agree(member.getId(), agreeAll(true));

        assertThat(rows()).hasSize(terms.size()).allSatisfy(row -> {
            assertThat(row.get("agreed_at")).isEqualTo(Timestamp.valueOf(PAST));
            assertThat(row.get("updated_at")).isNull();
        });
    }

    @Test
    @DisplayName("선택 약관 동의를 철회하면 동의일자를 비운다.")
    void agree_withdrawOptional_clearsAgreedAt() {
        termService.agree(member.getId(), agreeAll(true));

        termService.agree(member.getId(), agreeAll(false));

        Map<String, Object> optional = row(optionalTerm.getId());
        assertThat(optional.get("agreed_at")).isNull();
        assertThat(optional.get("updated_at")).isNotNull();
    }

    @Test
    @DisplayName("약관 버전이 올라간 뒤 다시 동의하면 새 버전과 새 동의일자로 갱신한다.")
    void agree_afterVersionUp_updatesVersionAndAgreedAt() {
        termService.agree(member.getId(), agreeAll(true));
        jdbcTemplate.update("UPDATE member_term SET agreed_at = ? WHERE member_id = ?",
                Timestamp.valueOf(PAST), member.getId());
        Long termId = terms.get(0).getId();
        jdbcTemplate.update("UPDATE term SET version = version + 1 WHERE term_id = ?", termId);
        entityManager.clear();

        termService.agree(member.getId(), agreeAll(true));

        Map<String, Object> updated = row(termId);
        assertThat(updated.get("term_version")).isEqualTo(2);
        assertThat(((Timestamp) updated.get("agreed_at")).toLocalDateTime()).isAfter(PAST);
        assertThat(updated.get("updated_at")).isNotNull();
        assertThat(row(terms.get(1).getId()).get("agreed_at")).isEqualTo(Timestamp.valueOf(PAST));
    }

    // 필수 약관은 모두 동의하고, 선택 약관만 optionalAgreed로 요청한다
    private TermReqDTO.Agree agreeAll(boolean optionalAgreed) {
        return new TermReqDTO.Agree(terms.stream()
                .map(term -> new TermReqDTO.Agreement(term.getId(), term.getIsRequired() || optionalAgreed))
                .toList());
    }

    private List<Map<String, Object>> rows() {
        return jdbcTemplate.queryForList(
                "SELECT term_id, term_version, agreed_at, updated_at FROM member_term WHERE member_id = ?",
                member.getId());
    }

    private Map<String, Object> row(Long termId) {
        return jdbcTemplate.queryForMap(
                "SELECT term_version, agreed_at, updated_at FROM member_term WHERE member_id = ? AND term_id = ?",
                member.getId(), termId);
    }
}
