package com.kiri.server.global.ai.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kiri.server.domain.mission.converter.MissionDescriptionSummarizer;
import com.kiri.server.domain.question.dto.PreferenceClassification;
import com.kiri.server.domain.question.enums.TasteType;
import com.kiri.server.global.ai.AiClient;
import com.kiri.server.global.ai.exception.AiException;
import com.kiri.server.global.ai.exception.code.AiErrorCode;
import com.kiri.server.global.ai.factory.PromptFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AiService {

    private final AiClient aiClient;
    private final ObjectMapper objectMapper;

    public PreferenceClassification classify(TasteType tasteType, String question, String answer) {

        String prompt = PromptFactory.preferenceClassification(tasteType, question, answer);

        String response = aiClient.generate(prompt);

        return parseClassification(response);
    }

    public String summarizeMission(String title, String description) {

        String prompt = PromptFactory.missionSummary(title, description);

        String response = aiClient.generate(prompt);

        return parseSummary(response);
    }

    // AiClient가 JSON 모드로 요청하므로 요약도 {"summary": "..."} 형식으로 받는다
    private String parseSummary(String response) {
        String summary;
        try {
            JsonNode node = objectMapper.readTree(cleanJson(response == null ? "" : response)).path("summary");
            summary = node.isTextual() ? node.asText() : "";
        } catch (JsonProcessingException e) {
            log.warn("AI 미션 요약 JSON 파싱 실패. response={}", response, e);
            throw new AiException(AiErrorCode.AI_RESPONSE_INVALID);
        }
        summary = summary.replaceAll("\\s+", " ").strip();
        summary = summary.replaceAll("^[\"'“”‘’]+|[\"'“”‘’]+$", "").strip();

        if (summary.isEmpty() || summary.length() > MissionDescriptionSummarizer.MAX_LENGTH) {
            log.warn("AI 미션 요약 결과가 비었거나 너무 김. response={}", response);
            throw new AiException(AiErrorCode.AI_RESPONSE_INVALID);
        }
        return summary;
    }

    private PreferenceClassification parseClassification(String response) {
        try {
            String json = cleanJson(response);

            PreferenceClassification classification = objectMapper.readValue(json, PreferenceClassification.class);

            return new PreferenceClassification(
                    classification.categories() == null ? List.of() : classification.categories(),
                    classification.indoorOutdoor(),
                    classification.durationLevel(),
                    classification.priceLevel(),
                    classification.activityLevel()
            );

        } catch (JsonProcessingException e) {
            log.error("AI 응답 JSON 파싱 실패. response={}", response, e);
            throw new AiException(AiErrorCode.AI_RESPONSE_INVALID);
        }
    }

    private String cleanJson(String response) {
        return response
                .replace("```json", "")
                .replace("```", "")
                .trim();
    }
}
