package com.kiri.server.domain.subway.service;

import com.kiri.server.domain.external.client.kakao.KakaoLocalClient;
import com.kiri.server.domain.external.client.kakao.dto.KakaoLocalResDTO;
import com.kiri.server.domain.external.exception.ExternalException;
import com.kiri.server.domain.external.exception.code.ExternalErrorCode;
import com.kiri.server.domain.subway.dto.SubwayExit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class SubwayExitFinderTest {

    private static final String EXIT_CATEGORY = "교통,수송 > 지하철,전철 > 지하철출구";

    @Mock
    private KakaoLocalClient kakaoLocalClient;

    @InjectMocks
    private SubwayExitFinder subwayExitFinder;

    @Test
    @DisplayName("1km 안에서 거리순으로 지하철출구를 검색해 가장 가까운 출구를 역명·호선·출구번호·거리로 돌려준다.")
    void findNearest() {
        given(kakaoLocalClient.searchKeywordNearby("지하철출구", 37.5725, 126.9768, 1000)).willReturn(List.of(
                exit("광화문역 5호선 2번출구", 70),
                exit("경복궁역 3호선 5번출구", 435)));

        Optional<SubwayExit> found = subwayExitFinder.findNearest(37.5725, 126.9768);

        assertThat(found).contains(new SubwayExit("광화문역", List.of("5호선"), "2", 70));
    }

    @Test
    @DisplayName("환승역에서 같은 출구가 호선별로 오면 호선을 모은다.")
    void nearest_transferLines() {
        Optional<SubwayExit> found = SubwayExitFinder.nearest(List.of(
                exit("종로3가역 5호선 4번출구", 197),
                exit("종로3가역 1호선 3번출구", 230),
                exit("종로3가역 3호선 4번출구", 205),
                exit("종로3가역 5호선 4번출구", 197)));

        assertThat(found).contains(new SubwayExit("종로3가역", List.of("5호선", "3호선"), "4", 197));
    }

    @Test
    @DisplayName("지하철출구가 아닌 장소와 이름을 해석할 수 없는 출구(임시폐쇄 등)는 건너뛴다.")
    void nearest_skipsOthers() {
        Optional<SubwayExit> found = SubwayExitFinder.nearest(List.of(
                new KakaoLocalResDTO.Place("광화문역 5호선", "교통,수송 > 지하철,전철 > 수도권5호선", 98),
                exit("문래역 2호선 7번출구(임시폐쇄)", 120),
                exit("을지로입구역 2호선 1-1번출구", 793)));

        assertThat(found).contains(new SubwayExit("을지로입구역", List.of("2호선"), "1-1", 793));
    }

    @Test
    @DisplayName("이름에 호선이 없으면 호선은 빈 목록이다.")
    void nearest_noLine() {
        assertThat(SubwayExitFinder.nearest(List.of(exit("서울역 3번출구", 150))))
                .contains(new SubwayExit("서울역", List.of(), "3", 150));
    }

    @Test
    @DisplayName("1km 안에 출구가 없으면 없음이다.")
    void nearest_tooFar() {
        assertThat(SubwayExitFinder.nearest(List.of(exit("망원역 6호선 1번출구", 1001)))).isEmpty();
        assertThat(SubwayExitFinder.nearest(List.of())).isEmpty();
    }

    @Test
    @DisplayName("카카오 조회에 실패하면 예외 없이 없음이다.")
    void findNearest_failure() {
        given(kakaoLocalClient.searchKeywordNearby(anyString(), anyDouble(), anyDouble(), anyInt()))
                .willThrow(new ExternalException(ExternalErrorCode.LIMIT_EXCEEDED));

        assertThat(subwayExitFinder.findNearest(37.5725, 126.9768)).isEmpty();
    }

    @Test
    @DisplayName("좌표가 없으면 카카오를 호출하지 않는다.")
    void findNearest_noCoordinate() {
        assertThat(subwayExitFinder.findNearest(null, 126.9768)).isEmpty();
        verifyNoInteractions(kakaoLocalClient);
    }

    private static KakaoLocalResDTO.Place exit(String name, int distance) {
        return new KakaoLocalResDTO.Place(name, EXIT_CATEGORY, distance);
    }
}
