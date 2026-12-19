package com.kiri.server.global;

import com.kiri.server.admin.auth.dto.AdminAuthDTO;
import com.kiri.server.admin.auth.entity.Admin;
import com.kiri.server.admin.auth.repository.AdminRepository;
import com.kiri.server.admin.auth.service.AdminAccountService;
import com.kiri.server.admin.common.AdminErrorCode;
import com.kiri.server.domain.family.converter.FamilyConverter;
import com.kiri.server.domain.family.dto.FamilyReqDTO;
import com.kiri.server.domain.family.entity.Family;
import com.kiri.server.domain.family.exception.code.FamilyErrorCode;
import com.kiri.server.domain.family.repository.FamilyRepository;
import com.kiri.server.domain.family.service.FamilyService;
import com.kiri.server.domain.member.dto.MemberDeviceReqDTO;
import com.kiri.server.domain.member.dto.MemberReqDTO;
import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.member.entity.MemberDevice;
import com.kiri.server.domain.member.enums.DeviceType;
import com.kiri.server.domain.member.exception.code.MemberErrorCode;
import com.kiri.server.domain.member.repository.MemberDeviceRepository;
import com.kiri.server.domain.member.repository.MemberRepository;
import com.kiri.server.domain.member.service.MemberDeviceService;
import com.kiri.server.domain.member.service.MemberService;
import com.kiri.server.domain.term.converter.TermConverter;
import com.kiri.server.domain.term.dto.TermReqDTO;
import com.kiri.server.domain.term.entity.Term;
import com.kiri.server.domain.term.repository.MemberTermRepository;
import com.kiri.server.domain.term.repository.TermRepository;
import com.kiri.server.domain.term.service.TermService;
import com.kiri.server.global.apiPayload.exception.ProjectException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 중복 검사를 통과한 뒤 다른 요청이 같은 값을 먼저 커밋하는 경합을 실제 DB로 재현한다.
// 다른 요청이 값을 넣고 커밋하지 않은 채 기다리는 동안 대상 요청을 보내면, 대상 요청의 조회에는 그 값이 안 보여 검사를 통과하고
// INSERT/UPDATE는 유니크 인덱스에서 대기한다. 그때 다른 요청을 커밋하면 대상 요청이 유니크 제약 위반을 받는다.
// 기기 등록·약관 동의는 upsert라서 위반 대신, 커밋된 행을 갱신하는 쪽으로 이어진다.
// 각 요청이 자기 트랜잭션을 커밋해야 하므로 테스트 트랜잭션을 쓰지 않고, 만든 데이터는 직접 지운다.
@SpringBootTest
class UniqueViolationRaceIntegrationTest {

    private static final long TIMEOUT_SECONDS = 10;

    @Autowired
    private MemberService memberService;
    @Autowired
    private MemberDeviceService memberDeviceService;
    @Autowired
    private FamilyService familyService;
    @Autowired
    private TermService termService;
    @Autowired
    private AdminAccountService adminAccountService;

    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private MemberDeviceRepository memberDeviceRepository;
    @Autowired
    private FamilyRepository familyRepository;
    @Autowired
    private TermRepository termRepository;
    @Autowired
    private MemberTermRepository memberTermRepository;
    @Autowired
    private AdminRepository adminRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6);
    private final List<Long> memberIds = new ArrayList<>();
    private final List<String> adminLoginIds = new ArrayList<>();

    private Member requester;
    private Member other;

    @BeforeEach
    void setUp() {
        requester = createMember("요청" + suffix);
        other = createMember("상대" + suffix);
    }

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
        for (Long memberId : memberIds) {
            jdbcTemplate.update("DELETE FROM member_term WHERE member_id = ?", memberId);
            jdbcTemplate.update("DELETE FROM member_device WHERE member_id = ?", memberId);
            jdbcTemplate.update("UPDATE member SET family_id = NULL WHERE member_id = ?", memberId);
            jdbcTemplate.update("DELETE FROM family WHERE owner_id = ?", memberId);
        }
        for (Long memberId : memberIds) {
            jdbcTemplate.update("DELETE FROM member WHERE member_id = ?", memberId);
        }
        for (String loginId : adminLoginIds) {
            jdbcTemplate.update("DELETE FROM admin WHERE login_id = ?", loginId);
        }
    }

    @Test
    @DisplayName("닉네임 설정 경합에서 진 요청은 MEMBER409_1을 받는다.")
    void updateNickname_lostRace_duplicateNickname() throws Exception {
        String nickname = "경합" + suffix;

        Throwable failure = raceAgainstUncommitted(
                () -> {
                    Member member = memberRepository.findById(other.getId()).orElseThrow();
                    member.updateNickname(nickname);
                    memberRepository.flush();
                },
                () -> memberService.updateNickname(requester.getId(), new MemberReqDTO.Nickname(nickname)));

        assertThat(failure).isInstanceOf(ProjectException.class)
                .extracting("errorCode").isEqualTo(MemberErrorCode.DUPLICATE_NICKNAME);
        assertThat(memberRepository.findById(requester.getId()).orElseThrow().getNickname())
                .isEqualTo("요청" + suffix);
    }

    @Test
    @DisplayName("가족 생성 경합에서 진 요청은 FAMILY409_1을 받는다.")
    void createFamily_lostRace_duplicateName() throws Exception {
        String name = "경합가족" + suffix;

        Throwable failure = raceAgainstUncommitted(
                () -> familyRepository.saveAndFlush(family(name, other)),
                () -> familyService.createFamily(requester.getId(), new FamilyReqDTO.Name(name)));

        assertThat(failure).isInstanceOf(ProjectException.class)
                .extracting("errorCode").isEqualTo(FamilyErrorCode.DUPLICATE_NAME);
        assertThat(memberRepository.findById(requester.getId()).orElseThrow().getFamily()).isNull();
    }

    @Test
    @DisplayName("가족명 변경 경합에서 진 요청은 FAMILY409_1을 받는다.")
    void updateFamilyName_lostRace_duplicateName() throws Exception {
        Family mine = familyRepository.save(family("원래가족" + suffix, requester));
        String name = "경합가족" + suffix;

        Throwable failure = raceAgainstUncommitted(
                () -> familyRepository.saveAndFlush(family(name, other)),
                () -> familyService.updateFamilyName(requester.getId(), mine.getId(), new FamilyReqDTO.Name(name)));

        assertThat(failure).isInstanceOf(ProjectException.class)
                .extracting("errorCode").isEqualTo(FamilyErrorCode.DUPLICATE_NAME);
        assertThat(familyRepository.findById(mine.getId()).orElseThrow().getName()).isEqualTo("원래가족" + suffix);
    }

    @Test
    @DisplayName("관리자 생성 경합에서 진 요청은 ADMIN409_1을 받는다.")
    void createAdmin_lostRace_duplicateLoginId() throws Exception {
        String loginId = "race-" + suffix;
        adminLoginIds.add(loginId);

        Throwable failure = raceAgainstUncommitted(
                () -> adminRepository.saveAndFlush(Admin.builder()
                        .loginId(loginId).passwordHash("hash").name("상대 관리자").build()),
                () -> adminAccountService.create(null,
                        new AdminAuthDTO.CreateAdminRequest(loginId, "password123!", "요청 관리자")));

        assertThat(failure).isInstanceOf(ProjectException.class)
                .extracting("errorCode").isEqualTo(AdminErrorCode.DUPLICATE_LOGIN_ID);
        assertThat(adminRepository.findByLoginId(loginId).orElseThrow().getName()).isEqualTo("상대 관리자");
    }

    @Test
    @DisplayName("약관 동의 경합에서 진 요청도 성공하고, 먼저 저장된 동의 기록을 갱신한다.")
    void agree_lostRace_succeedsAndUpdates() throws Exception {
        List<Term> terms = termRepository.findAllByOrderByIdAsc();
        assertThat(terms).isNotEmpty();
        Long firstTermId = terms.get(0).getId();
        TermReqDTO.Agree request = new TermReqDTO.Agree(terms.stream()
                .map(term -> new TermReqDTO.Agreement(term.getId(), true))
                .toList());

        Throwable failure = raceAgainstUncommitted(
                // 다른 요청이 첫 약관을 미동의로 먼저 저장한 상황
                () -> memberTermRepository.saveAndFlush(TermConverter.toMemberTerm(
                        memberRepository.getReferenceById(requester.getId()),
                        termRepository.getReferenceById(firstTermId), false)),
                () -> {
                    termService.agree(requester.getId(), request);
                    return null;
                });

        assertThat(failure).isNull();
        assertThat(countMemberTerms("member_id = ?", requester.getId())).isEqualTo(terms.size());
        assertThat(countMemberTerms("member_id = ? AND agreed_at IS NOT NULL", requester.getId())).isEqualTo(terms.size());
        assertThat(memberTermRepository.areAllRequiredTermsAgreed(requester.getId())).isTrue();
    }

    @Test
    @DisplayName("기기 등록 경합에서 진 요청도 성공하고, 먼저 저장된 기기를 갱신한다.")
    void registerDevice_lostRace_succeedsAndUpdates() throws Exception {
        String deviceIdentifier = "device-" + suffix;

        Throwable failure = raceAgainstUncommitted(
                () -> memberDeviceRepository.saveAndFlush(MemberDevice.builder()
                        .member(memberRepository.getReferenceById(requester.getId()))
                        .fcmToken("token-old-" + suffix)
                        .deviceType(DeviceType.ANDROID)
                        .deviceIdentifier(deviceIdentifier)
                        .build()),
                () -> {
                    memberDeviceService.registerDevice(requester.getId(),
                            new MemberDeviceReqDTO.Register("token-new-" + suffix, DeviceType.IOS, deviceIdentifier));
                    return null;
                });

        assertThat(failure).isNull();
        assertThat(memberDeviceRepository.findAllByMemberId(requester.getId()))
                .singleElement()
                .satisfies(device -> {
                    assertThat(device.getFcmToken()).isEqualTo("token-new-" + suffix);
                    assertThat(device.getDeviceType()).isEqualTo(DeviceType.IOS);
                });
    }

    @Test
    @DisplayName("경합 없이 이미 있는 닉네임이면 기존처럼 중복 검사에서 MEMBER409_1을 받는다.")
    void updateNickname_existing_duplicateNickname() {
        assertThatThrownBy(() -> memberService.updateNickname(requester.getId(),
                new MemberReqDTO.Nickname(other.getNickname())))
                .isInstanceOf(ProjectException.class)
                .extracting("errorCode").isEqualTo(MemberErrorCode.DUPLICATE_NICKNAME);
    }

    // 다른 요청(otherWrite)을 커밋하지 않은 채 대상 요청(request)을 보내고, 대상 요청이 대기하면 다른 요청을 커밋한다.
    // 대상 요청이 성공하면 null, 실패하면 그 예외를 돌려준다.
    private Throwable raceAgainstUncommitted(Runnable otherWrite, Callable<?> request) throws Exception {
        CountDownLatch written = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger otherPid = new AtomicInteger();

        Future<?> otherTx = executor.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            otherWrite.run();
            otherPid.set(jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class));
            written.countDown();
            awaitQuietly(release);
        }));
        if (!written.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            otherTx.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            throw new AssertionError("다른 요청이 값을 쓰지 못했습니다.");
        }

        Future<?> target = executor.submit(request);
        boolean blocked = waitUntilBlocked(target, otherPid.get());
        release.countDown();
        otherTx.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        assertThat(blocked).as("대상 요청이 다른 요청의 미커밋 행 때문에 대기해야 경합이 재현된다").isTrue();
        try {
            target.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return null;
        } catch (ExecutionException e) {
            return e.getCause();
        }
    }

    // DB 전체의 대기 잠금을 세면 무관한 세션의 대기도 잡히므로, 다른 요청 세션에 막혀 대기 중인 세션만 센다.
    private boolean waitUntilBlocked(Future<?> target, int blockerPid) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
        while (System.nanoTime() < deadline && !target.isDone()) {
            Integer waiting = jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM pg_stat_activity WHERE ? = ANY(pg_blocking_pids(pid))", Integer.class, blockerPid);
            if (waiting != null && waiting > 0) {
                return true;
            }
            Thread.sleep(20);
        }
        return false;
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            if (!latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("대상 요청을 기다리다 시간이 초과됐습니다.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private Member createMember(String nickname) {
        Member member = memberRepository.save(Member.builder().nickname(nickname).build());
        memberIds.add(member.getId());
        return member;
    }

    private Family family(String name, Member owner) {
        String code = UUID.randomUUID().toString().replace("-", "");
        return FamilyConverter.toFamily(name, owner,
                code.substring(0, 6).toUpperCase(), code, LocalDateTime.now().plusDays(7));
    }

    private Integer countMemberTerms(String condition, Long memberId) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM member_term WHERE " + condition, Integer.class, memberId);
    }
}
