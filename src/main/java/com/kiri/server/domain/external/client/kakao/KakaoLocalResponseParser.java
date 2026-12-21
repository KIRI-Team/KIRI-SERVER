package com.kiri.server.domain.external.client.kakao;

import com.kiri.server.domain.external.client.kakao.dto.KakaoLocalResDTO;
import com.kiri.server.domain.external.exception.ExternalException;
import com.kiri.server.domain.external.exception.code.ExternalErrorCode;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

public class KakaoLocalResponseParser {

    private static final int SNIPPET_LENGTH = 200;
    private static final double MAX_LATITUDE = 90;
    private static final double MAX_LONGITUDE = 180;

    private final ObjectMapper objectMapper;

    public KakaoLocalResponseParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public List<KakaoLocalResDTO.Place> parse(String body) {
        if (body == null || body.isBlank()) {
            throw new ExternalException(ExternalErrorCode.INVALID_RESPONSE, "빈 응답");
        }
        JsonNode documents = readTree(body).path("documents");
        if (!documents.isArray()) {
            throw new ExternalException(ExternalErrorCode.INVALID_RESPONSE, snippet(body));
        }

        List<KakaoLocalResDTO.Place> places = new ArrayList<>();
        for (JsonNode document : documents.values()) {
            places.add(new KakaoLocalResDTO.Place(
                    text(document, "place_name"),
                    text(document, "category_name"),
                    distance(document),
                    coordinate(document, "y", MAX_LATITUDE),
                    coordinate(document, "x", MAX_LONGITUDE)));
        }
        return places;
    }

    // 쿼터 초과는 HTTP 400에 code -10으로 옴
    public Integer errorCode(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        try {
            JsonNode code = objectMapper.readTree(body).path("code");
            return code.isNumber() ? code.asInt() : null;
        } catch (JacksonException e) {
            return null;
        }
    }

    private JsonNode readTree(String body) {
        try {
            return objectMapper.readTree(body);
        } catch (JacksonException e) {
            throw new ExternalException(ExternalErrorCode.INVALID_RESPONSE, snippet(body), e);
        }
    }

    // x, y를 주지 않으면 빈 문자열로 옴
    private static Integer distance(JsonNode document) {
        String value = text(document, "distance");
        if (value == null) {
            return null;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // 범위를 벗어난 값은 좌표를 모르는 것으로 봄
    private static Double coordinate(JsonNode document, String field, double max) {
        String value = text(document, field);
        if (value == null) {
            return null;
        }
        try {
            double number = Double.parseDouble(value);
            return Double.isFinite(number) && Math.abs(number) <= max ? number : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String text(JsonNode node, String field) {
        String value = node.path(field).asString(null);
        return value == null || value.isBlank() ? null : value.trim();
    }

    static String snippet(String body) {
        return body.length() <= SNIPPET_LENGTH ? body : body.substring(0, SNIPPET_LENGTH);
    }
}
