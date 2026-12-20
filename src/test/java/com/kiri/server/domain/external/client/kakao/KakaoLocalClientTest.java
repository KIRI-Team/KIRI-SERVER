package com.kiri.server.domain.external.client.kakao;

import com.kiri.server.domain.external.client.kakao.dto.KakaoLocalResDTO;
import com.kiri.server.domain.external.exception.ExternalException;
import com.kiri.server.domain.external.exception.code.ExternalErrorCode;
import com.kiri.server.global.config.RestClientConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.ExpectedCount.never;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class KakaoLocalClientTest {

    private static final String BASE_URL = "https://dapi.kakao.com";
    private static final String REST_API_KEY = "testRestApiKey123";

    private static final String EXITS = """
            {"documents":[
              {"place_name":"광화문역 5호선 2번출구","category_name":"교통,수송 > 지하철,전철 > 지하철출구","distance":"70","x":"126.9767","y":"37.5719"},
              {"place_name":"경복궁역 3호선 5번출구","category_name":"교통,수송 > 지하철,전철 > 지하철출구","distance":"435","x":"126.9731","y":"37.5759"}
            ],"meta":{"is_end":false,"pageable_count":45,"total_count":51}}
            """;

    @Test
    @DisplayName("인증 헤더와 좌표, 반경, 거리순 정렬을 담아 키워드 검색을 요청한다.")
    void searchKeywordNearby_request() {
        Fixture fixture = fixture(REST_API_KEY);
        fixture.server.expect(requestTo(startsWith(BASE_URL + "/v2/local/search/keyword.json?")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "KakaoAK " + REST_API_KEY))
                .andExpect(queryParam("x", "126.9768"))
                .andExpect(queryParam("y", "37.5725"))
                .andExpect(queryParam("radius", "1000"))
                .andExpect(queryParam("sort", "distance"))
                .andRespond(withSuccess(EXITS, MediaType.APPLICATION_JSON));

        fixture.client.searchKeywordNearby("지하철출구", 37.5725, 126.9768, 1000);

        fixture.server.verify();
    }

    @Test
    @DisplayName("검색 결과를 장소명, 분류, 거리로 변환한다.")
    void searchKeywordNearby_parses() {
        Fixture fixture = fixture(REST_API_KEY);
        fixture.server.expect(anything()).andRespond(withSuccess(EXITS, MediaType.APPLICATION_JSON));

        List<KakaoLocalResDTO.Place> places = fixture.client.searchKeywordNearby("지하철출구", 37.5725, 126.9768, 1000);

        assertThat(places).extracting(KakaoLocalResDTO.Place::placeName, KakaoLocalResDTO.Place::distance)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("광화문역 5호선 2번출구", 70),
                        org.assertj.core.groups.Tuple.tuple("경복궁역 3호선 5번출구", 435));
        assertThat(places.getFirst().categoryName()).endsWith("지하철출구");
        assertThat(places.getFirst())
                .extracting(KakaoLocalResDTO.Place::latitude, KakaoLocalResDTO.Place::longitude)
                .containsExactly(37.5719, 126.9767);
    }

    @Test
    @DisplayName("범위를 벗어난 좌표는 null로 변환한다.")
    void searchKeywordNearby_outOfRangeCoordinate() {
        Fixture fixture = fixture(REST_API_KEY);
        fixture.server.expect(anything()).andRespond(withSuccess("""
                {"documents":[
                  {"place_name":"종로3가역 3호선 4번출구","category_name":"교통,수송 > 지하철,전철 > 지하철출구","distance":"199","x":"486.992","y":"37.5711"},
                  {"place_name":"종로3가역 1호선 3번출구","category_name":"교통,수송 > 지하철,전철 > 지하철출구","distance":"230","x":"126.9913","y":"NaN"}
                ],"meta":{"is_end":true}}
                """, MediaType.APPLICATION_JSON));

        List<KakaoLocalResDTO.Place> places = fixture.client.searchKeywordNearby("지하철출구", 37.5725, 126.9768, 1000);

        assertThat(places.get(0).longitude()).isNull();
        assertThat(places.get(0).latitude()).isEqualTo(37.5711);
        assertThat(places.get(1).latitude()).isNull();
    }

    @Test
    @DisplayName("REST API 키가 없으면 호출하지 않고 SERVICE_KEY_MISSING 예외가 발생한다.")
    void missingKey() {
        Fixture fixture = fixture(" ");
        fixture.server.expect(never(), anything());

        assertThatThrownBy(() -> fixture.client.searchKeywordNearby("지하철출구", 37.5725, 126.9768, 1000))
                .isInstanceOf(ExternalException.class)
                .extracting("errorCode").isEqualTo(ExternalErrorCode.SERVICE_KEY_MISSING);
        fixture.server.verify();
    }

    @Test
    @DisplayName("401·403이면 SERVICE_KEY_INVALID 예외가 발생한다.")
    void invalidKey() {
        Fixture fixture = fixture(REST_API_KEY);
        fixture.server.expect(anything()).andRespond(withStatus(HttpStatus.FORBIDDEN)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"errorType\":\"NotAuthorizedError\",\"message\":\"App disabled OPEN_MAP_AND_LOCAL service.\"}"));

        assertThatThrownBy(() -> fixture.client.searchKeywordNearby("지하철출구", 37.5725, 126.9768, 1000))
                .isInstanceOf(ExternalException.class)
                .extracting("errorCode").isEqualTo(ExternalErrorCode.SERVICE_KEY_INVALID);
    }

    @Test
    @DisplayName("쿼터를 넘으면(400, code -10) LIMIT_EXCEEDED 예외가 발생한다.")
    void quotaExceeded() {
        Fixture fixture = fixture(REST_API_KEY);
        fixture.server.expect(anything()).andRespond(withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"code\":-10,\"msg\":\"API limit has been exceeded.\"}"));

        assertThatThrownBy(() -> fixture.client.searchKeywordNearby("지하철출구", 37.5725, 126.9768, 1000))
                .isInstanceOf(ExternalException.class)
                .extracting("errorCode").isEqualTo(ExternalErrorCode.LIMIT_EXCEEDED);
    }

    @Test
    @DisplayName("그 밖의 오류 응답이면 CALL_FAILED 예외가 발생한다.")
    void serverError() {
        Fixture fixture = fixture(REST_API_KEY);
        fixture.server.expect(anything()).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThatThrownBy(() -> fixture.client.searchKeywordNearby("지하철출구", 37.5725, 126.9768, 1000))
                .isInstanceOf(ExternalException.class)
                .extracting("errorCode").isEqualTo(ExternalErrorCode.CALL_FAILED);
    }

    @Test
    @DisplayName("documents가 없는 응답이면 INVALID_RESPONSE 예외가 발생한다.")
    void invalidBody() {
        Fixture fixture = fixture(REST_API_KEY);
        fixture.server.expect(anything()).andRespond(withSuccess("<html>점검 중</html>", MediaType.TEXT_HTML));

        assertThatThrownBy(() -> fixture.client.searchKeywordNearby("지하철출구", 37.5725, 126.9768, 1000))
                .isInstanceOf(ExternalException.class)
                .extracting("errorCode").isEqualTo(ExternalErrorCode.INVALID_RESPONSE);
    }

    private Fixture fixture(String restApiKey) {
        KakaoLocalProperties properties = new KakaoLocalProperties(BASE_URL, restApiKey,
                Duration.ofSeconds(1), Duration.ofSeconds(1));
        RestClient.Builder builder = RestClient.builder()
                .uriBuilderFactory(RestClientConfig.strictUriBuilderFactory(BASE_URL));
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        KakaoLocalClient client = new KakaoLocalClient(builder.build(), properties, new JsonMapper());
        return new Fixture(client, server);
    }

    private record Fixture(KakaoLocalClient client, MockRestServiceServer server) {
    }
}
