package com.kiri.server.domain.setting;

import com.kiri.server.admin.AdminFixtures;
import com.kiri.server.domain.member.entity.Member;
import com.kiri.server.domain.member.enums.FamilyRole;
import com.kiri.server.domain.notification.service.NotificationService;
import com.kiri.server.domain.setting.entity.MemberSetting;
import com.kiri.server.domain.setting.repository.MemberSettingRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(AdminFixtures.class)
class NotificationSettingIntegrationTest {

    private static final String URL = "/api/v1/members/notification-settings";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AdminFixtures fx;
    @Autowired
    private EntityManager em;
    @Autowired
    private MemberSettingRepository memberSettingRepository;
    @Autowired
    private NotificationService notificationService;

    private Member mom;

    @BeforeEach
    void setUp() {
        mom = fx.member("엄마");
        fx.family("우리집", mom);
        em.flush();
    }

    private UsernamePasswordAuthenticationToken as(Member member) {
        return new UsernamePasswordAuthenticationToken(member.getId(), null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }

    private MemberSetting settingOf(Member member) {
        em.flush();
        em.clear();
        return memberSettingRepository.findByMemberId(member.getId()).orElseThrow();
    }

    @Test
    @DisplayName("설정이 없는 회원은 조회할 때 기본값(켜짐, 20:00)으로 만들어 돌려주고, 다시 조회해도 1행만 남는다")
    void getCreatesDefault() throws Exception {
        assertThat(memberSettingRepository.findByMemberId(mom.getId())).isEmpty();

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(get(URL).with(authentication(as(mom))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value("SETTING200_1"))
                    .andExpect(jsonPath("$.result.allNotificationEnabled").value(true))
                    .andExpect(jsonPath("$.result.questionReminderTime").value("20:00"));
        }

        em.flush();
        Long rows = em.createQuery("select count(s) from MemberSetting s where s.member.id = :id", Long.class)
                .setParameter("id", mom.getId()).getSingleResult();
        assertThat(rows).isEqualTo(1);
    }

    @Test
    @DisplayName("보낸 항목만 바꾸고 바뀐 전체 설정을 돌려준다")
    void partialUpdate() throws Exception {
        mockMvc.perform(patch(URL).with(authentication(as(mom))).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"questionReminderTime\":\"21:30\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SETTING200_2"))
                .andExpect(jsonPath("$.result.allNotificationEnabled").value(true))
                .andExpect(jsonPath("$.result.questionReminderTime").value("21:30"));

        mockMvc.perform(patch(URL).with(authentication(as(mom))).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allNotificationEnabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.allNotificationEnabled").value(false))
                .andExpect(jsonPath("$.result.questionReminderTime").value("21:30"));

        MemberSetting saved = settingOf(mom);
        assertThat(saved.getIsAllNotificationEnabled()).isFalse();
        assertThat(saved.getRegularNotificationTime()).isEqualTo(LocalTime.of(21, 30));
    }

    @ParameterizedTest
    @ValueSource(strings = {"09:00", "21:59"})
    @DisplayName("09:00과 21:59는 경계값으로 허용한다")
    void boundaryAllowed(String time) throws Exception {
        mockMvc.perform(patch(URL).with(authentication(as(mom))).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"questionReminderTime\":\"" + time + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.questionReminderTime").value(time));
    }

    @ParameterizedTest
    @ValueSource(strings = {"08:59", "22:00", "23:30", "00:00"})
    @DisplayName("09:00~21:59 밖의 시간은 SETTING400_1로 거절하고 설정을 바꾸지 않는다")
    void outOfRangeRejected(String time) throws Exception {
        mockMvc.perform(patch(URL).with(authentication(as(mom))).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allNotificationEnabled\":false,\"questionReminderTime\":\"" + time + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SETTING400_1"));

        mockMvc.perform(get(URL).with(authentication(as(mom))))
                .andExpect(jsonPath("$.result.allNotificationEnabled").value(true))
                .andExpect(jsonPath("$.result.questionReminderTime").value("20:00"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"20:00:30", "8:00", "20시", "25:00"})
    @DisplayName("HH:mm 형식이 아니면 400으로 거절한다")
    void badFormatRejected(String time) throws Exception {
        mockMvc.perform(patch(URL).with(authentication(as(mom))).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"questionReminderTime\":\"" + time + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON400_1"));
    }

    @Test
    @DisplayName("전체 알림을 끄면 발송 직전 확인에서 푸시가 막힌다")
    void turningOffBlocksPush() throws Exception {
        Long familyId = mom.getFamily().getId();
        assertThat(notificationService.isPushBlocked(mom.getId(), familyId)).isFalse();

        mockMvc.perform(patch(URL).with(authentication(as(mom))).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allNotificationEnabled\":false}"))
                .andExpect(status().isOk());
        em.flush();
        em.clear();

        assertThat(notificationService.isPushBlocked(mom.getId(), familyId)).isTrue();
    }

    @Test
    @DisplayName("다른 회원의 설정은 바뀌지 않는다")
    void otherMemberUntouched() throws Exception {
        Member son = fx.join(fx.member("아들"), mom.getFamily(), FamilyRole.SON, LocalDateTime.of(2026, 12, 1, 10, 0));
        em.flush();

        mockMvc.perform(patch(URL).with(authentication(as(mom))).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allNotificationEnabled\":false}"))
                .andExpect(status().isOk());

        mockMvc.perform(get(URL).with(authentication(as(son))))
                .andExpect(jsonPath("$.result.allNotificationEnabled").value(true));
    }
}
