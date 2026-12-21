package com.kiri.server.global.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kiri.server.domain.mission.dto.AnswerMatchDTO;
import com.kiri.server.domain.mission.enums.Category;
import com.kiri.server.domain.question.dto.PreferenceClassification;
import com.kiri.server.domain.question.enums.TasteType;
import com.kiri.server.domain.taste.enums.PriceLevel;
import com.kiri.server.global.ai.AiClient;
import com.kiri.server.global.ai.exception.AiException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AiServiceTest {

    private static final List<AnswerMatchDTO.MissionCandidate> MATCH_MISSIONS = List.of(
            new AnswerMatchDTO.MissionCandidate(55L, "여의도 한강공원 산책하기", Category.OUTDOOR, "한강을 따라 걷는 공원이다."));

    private static final List<AnswerMatchDTO.AnswerCandidate> MATCH_ANSWERS = List.of(
            new AnswerMatchDTO.AnswerCandidate(345L, 10L, "요즘 가장 가 보고 싶은 곳은?", "한강"));

    private final AiClient aiClient = mock(AiClient.class);

    private final ObjectMapper objectMapper = new ObjectMapper();

    private final AiService aiService = new AiService(aiClient, objectMapper);

    @Test
    @DisplayName("CATEGORY 응답을 정상적으로 파싱한다")
    void parseCategoryResponse() {
        when(aiClient.generate(anyString()))
                .thenReturn("""
                        {
                          "categories": ["EXHIBITION", "POPUP"]
                        }
                        """);

        PreferenceClassification result = aiService.classify(TasteType.CATEGORY, "주말에 어떤 활동을 하고 싶나요?", "전시회나 팝업스토어를 구경하고 싶어요.");

        assertThat(result.categories()).containsExactly(Category.EXHIBITION, Category.POPUP);

        assertThat(result.indoorOutdoor()).isNull();
        assertThat(result.durationLevel()).isNull();
        assertThat(result.priceLevel()).isNull();
        assertThat(result.activityLevel()).isNull();
    }

    @Test
    @DisplayName("PRICE 응답을 정상적으로 파싱한다.")
    void parsePriceResponse() {
        when(aiClient.generate(anyString()))
                .thenReturn("""
                        {
                          "priceLevel": "FREE"
                        }
                        """);

        PreferenceClassification result = aiService.classify(TasteType.PRICE, "어떤 가격대의 활동을 선호하나요?", "가능하면 무료인 활동이 좋아요.");

        assertThat(result.priceLevel()).isEqualTo(PriceLevel.FREE);

        assertThat(result.categories()).isEmpty();
    }

    @Test
    @DisplayName("JSON 코드블록 형태의 응답도 정상적으로 파싱한다.")
    void parseJsonCodeBlockResponse() {
        when(aiClient.generate(anyString()))
                .thenReturn("""
                        ```json
                        {
                          "priceLevel": "FREE"
                        }
                        ```
                        """);

        PreferenceClassification result = aiService.classify(TasteType.PRICE, "어떤 가격대의 활동을 선호하나요?", "무료가 좋아요.");

        assertThat(result.priceLevel()).isEqualTo(PriceLevel.FREE);
    }

    @Test
    @DisplayName("잘못된 JSON 응답이 반환되면 AI 응답 오류를 발생시킨다.")
    void throwExceptionWhenResponseIsInvalidJson() {
        when(aiClient.generate(anyString()))
                .thenReturn("""
                        {
                          "priceLevel":
                        """);

        assertThatThrownBy(() -> aiService.classify(TasteType.PRICE, "어떤 가격대의 활동을 선호하나요?", "무료가 좋아요.")).isInstanceOf(AiException.class);
    }

    @Test
    @DisplayName("미션 요약 JSON에서 summary를 꺼내 앞뒤 따옴표와 줄바꿈을 정리해 돌려준다.")
    void summarizeMission_trimsResponse() {
        when(aiClient.generate(anyString()))
                .thenReturn("{\"summary\": \"“경복궁 옆에서 동시대 미술 전시를\\n만날 수 있는 미술관이다.”\"}");

        String summary = aiService.summarizeMission("국립현대미술관 관람하기", "원문");

        assertThat(summary).isEqualTo("경복궁 옆에서 동시대 미술 전시를 만날 수 있는 미술관이다.");
    }

    @Test
    @DisplayName("미션 요약 응답이 90자를 넘으면 AI 응답 오류를 발생시킨다.")
    void summarizeMission_tooLong() {
        when(aiClient.generate(anyString())).thenReturn("{\"summary\": \"" + "가".repeat(91) + "\"}");

        assertThatThrownBy(() -> aiService.summarizeMission("제목", "원문")).isInstanceOf(AiException.class);
    }

    @Test
    @DisplayName("미션 요약 응답이 비어 있으면 AI 응답 오류를 발생시킨다.")
    void summarizeMission_blank() {
        when(aiClient.generate(anyString())).thenReturn("{\"summary\": \"  \"}");

        assertThatThrownBy(() -> aiService.summarizeMission("제목", "원문")).isInstanceOf(AiException.class);
    }

    @Test
    @DisplayName("미션 요약 응답이 JSON이 아니면 AI 응답 오류를 발생시킨다.")
    void summarizeMission_notJson() {
        when(aiClient.generate(anyString())).thenReturn("경복궁 옆 미술관이다.");

        assertThatThrownBy(() -> aiService.summarizeMission("제목", "원문")).isInstanceOf(AiException.class);
    }

    @Test
    @DisplayName("답변-미션 판단 응답에서 미션 ID와 답변 ID를 꺼낸다. 문자열로 온 ID도 받는다.")
    void matchAnswerToMission_parsesIds() {
        when(aiClient.generate(anyString())).thenReturn("{\"missionId\": 55, \"answerId\": \"345\"}");

        AnswerMatchDTO.Match match = aiService.matchAnswerToMission(MATCH_MISSIONS, MATCH_ANSWERS);

        assertThat(match).isEqualTo(new AnswerMatchDTO.Match(55L, 345L));
    }

    @Test
    @DisplayName("이어지는 미션과 답변이 없다는 응답이면 null을 돌려준다.")
    void matchAnswerToMission_noMatch() {
        when(aiClient.generate(anyString())).thenReturn("{\"missionId\": null, \"answerId\": null}");

        assertThat(aiService.matchAnswerToMission(MATCH_MISSIONS, MATCH_ANSWERS)).isNull();
    }

    @Test
    @DisplayName("미션 ID나 답변 ID 중 하나만 오면 이어지는 쌍이 없는 것으로 본다.")
    void matchAnswerToMission_partial() {
        when(aiClient.generate(anyString())).thenReturn("{\"missionId\": 55}");

        assertThat(aiService.matchAnswerToMission(MATCH_MISSIONS, MATCH_ANSWERS)).isNull();
    }

    @Test
    @DisplayName("답변-미션 판단 응답이 JSON 객체가 아니면 AI 응답 오류를 발생시킨다.")
    void matchAnswerToMission_notJsonObject() {
        when(aiClient.generate(anyString())).thenReturn("[55, 345]");

        assertThatThrownBy(() -> aiService.matchAnswerToMission(MATCH_MISSIONS, MATCH_ANSWERS)).isInstanceOf(AiException.class);
    }

    @Test
    @DisplayName("답변-미션 판단 응답이 JSON이 아니면 AI 응답 오류를 발생시킨다.")
    void matchAnswerToMission_notJson() {
        when(aiClient.generate(anyString())).thenReturn("미션 55와 답변 345가 이어집니다.");

        assertThatThrownBy(() -> aiService.matchAnswerToMission(MATCH_MISSIONS, MATCH_ANSWERS)).isInstanceOf(AiException.class);
    }

    @Test
    @DisplayName("답변-미션 판단 프롬프트는 같은 질문의 답변을 질문 아래에 묶고, 줄바꿈을 없애고, 긴 답변은 줄인다.")
    void matchAnswerToMission_prompt() {
        when(aiClient.generate(anyString())).thenReturn("{\"missionId\": null, \"answerId\": null}");
        List<AnswerMatchDTO.AnswerCandidate> answers = List.of(
                new AnswerMatchDTO.AnswerCandidate(101L, 10L, "이번 겨울에 꼭 해보고 싶은 것은?", "스케이트\n타기"),
                new AnswerMatchDTO.AnswerCandidate(102L, 10L, "이번 겨울에 꼭 해보고 싶은 것은?", "가".repeat(200)),
                new AnswerMatchDTO.AnswerCandidate(201L, 20L, "요즘 가장 먹고 싶은 음식은?", "떡볶이"));

        aiService.matchAnswerToMission(MATCH_MISSIONS, answers);

        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(aiClient).generate(prompt.capture());
        assertThat(prompt.getValue())
                .containsOnlyOnce("질문: 이번 겨울에 꼭 해보고 싶은 것은?")
                .contains("- 답변 ID 101: 스케이트 타기")
                .contains("- 답변 ID 102: " + "가".repeat(150) + "…")
                .doesNotContain("가".repeat(151))
                .contains("질문: 요즘 가장 먹고 싶은 음식은?\n- 답변 ID 201: 떡볶이")
                .contains("- 미션 ID 55 | 야외 | 여의도 한강공원 산책하기 | 한강을 따라 걷는 공원이다.");
    }
}
