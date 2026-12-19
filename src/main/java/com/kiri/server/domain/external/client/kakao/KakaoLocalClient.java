package com.kiri.server.domain.external.client.kakao;

import com.kiri.server.domain.external.client.kakao.dto.KakaoLocalResDTO;
import com.kiri.server.domain.external.exception.ExternalException;
import com.kiri.server.domain.external.exception.code.ExternalErrorCode;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriBuilder;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// 카카오 운영정책상 응답을 저장·캐시해 다시 쓸 수 없어 필요할 때마다 실시간으로 호출
@Component
public class KakaoLocalClient {

    private static final String KEYWORD_PATH = "/v2/local/search/keyword.json";
    private static final int PAGE_SIZE = 15;
    private static final int QUOTA_EXCEEDED_CODE = -10;

    private final RestClient kakaoLocalRestClient;
    private final KakaoLocalProperties properties;
    private final KakaoLocalResponseParser parser;

    public KakaoLocalClient(RestClient kakaoLocalRestClient, KakaoLocalProperties properties, ObjectMapper objectMapper) {
        this.kakaoLocalRestClient = kakaoLocalRestClient;
        this.properties = properties;
        this.parser = new KakaoLocalResponseParser(objectMapper);
    }

    // 좌표에서 가까운 순으로 키워드 장소 검색
    public List<KakaoLocalResDTO.Place> searchKeywordNearby(String query, double latitude, double longitude,
                                                            int radiusMeters) {
        if (!properties.hasRestApiKey()) {
            throw new ExternalException(ExternalErrorCode.SERVICE_KEY_MISSING);
        }

        Map<String, String> params = new LinkedHashMap<>();
        params.put("query", query);
        params.put("x", String.valueOf(longitude));
        params.put("y", String.valueOf(latitude));
        params.put("radius", String.valueOf(radiusMeters));
        params.put("sort", "distance");
        params.put("size", String.valueOf(PAGE_SIZE));

        Response response;
        try {
            response = kakaoLocalRestClient.get()
                    .uri(uriBuilder -> buildUri(uriBuilder, params))
                    .header(HttpHeaders.AUTHORIZATION, "KakaoAK " + properties.restApiKey())
                    .exchange((request, clientResponse) -> new Response(
                            clientResponse.getStatusCode(),
                            new String(clientResponse.getBody().readAllBytes(), StandardCharsets.UTF_8)));
        } catch (RestClientException e) {
            throw new ExternalException(ExternalErrorCode.CALL_FAILED, KEYWORD_PATH + " " + e.getMessage(), e);
        }

        int status = response.status().value();
        if (status == 401 || status == 403) {
            throw new ExternalException(ExternalErrorCode.SERVICE_KEY_INVALID,
                    KEYWORD_PATH + " HTTP " + status + " " + KakaoLocalResponseParser.snippet(response.body()));
        }
        if (status == 429 || Integer.valueOf(QUOTA_EXCEEDED_CODE).equals(parser.errorCode(response.body()))) {
            throw new ExternalException(ExternalErrorCode.LIMIT_EXCEEDED, KEYWORD_PATH + " HTTP " + status);
        }
        if (!response.status().is2xxSuccessful()) {
            throw new ExternalException(ExternalErrorCode.CALL_FAILED,
                    KEYWORD_PATH + " HTTP " + status + " " + KakaoLocalResponseParser.snippet(response.body()));
        }
        return parser.parse(response.body());
    }

    private static URI buildUri(UriBuilder uriBuilder, Map<String, String> params) {
        uriBuilder.path(KEYWORD_PATH);
        params.keySet().forEach(name -> uriBuilder.queryParam(name, "{" + name + "}"));
        return uriBuilder.build(params);
    }

    private record Response(HttpStatusCode status, String body) {
    }
}
