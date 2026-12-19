package com.kiri.server.global.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kiri.server.domain.mission.enums.Category;
import com.kiri.server.domain.question.dto.PreferenceClassification;
import com.kiri.server.domain.question.enums.TasteType;
import com.kiri.server.domain.taste.enums.PriceLevel;
import com.kiri.server.global.ai.AiClient;
import com.kiri.server.global.ai.exception.AiException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AiServiceTest {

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
}
