package com.kiri.server.domain.subway.service;

import com.kiri.server.domain.external.client.kakao.KakaoLocalClient;
import com.kiri.server.domain.external.client.kakao.dto.KakaoLocalResDTO;
import com.kiri.server.domain.external.exception.ExternalException;
import com.kiri.server.domain.external.exception.code.ExternalErrorCode;
import com.kiri.server.domain.subway.dto.SubwayExit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// 장소 좌표에서 가장 가까운 지하철 출구. 기준 거리 밖이거나 조회에 실패하면 없음
@Slf4j
@Service
@RequiredArgsConstructor
public class SubwayExitFinder {

    // 이보다 멀면 화면에서 숨김 (PM 확인 전 제안값)
    static final int MAX_DISTANCE_METERS = 1000;
    // 이름과 출구번호가 같아도 이보다 떨어져 있으면 다른 출구로 봄 (예: 2호선·경의중앙선 신촌역)
    static final double SAME_EXIT_METERS = 50;
    private static final double EARTH_RADIUS_METERS = 6_371_000;
    private static final String EXIT_QUERY = "지하철출구";
    private static final String EXIT_CATEGORY = "지하철출구";
    // "광화문역 5호선 2번출구", "을지로입구역 2호선 1-1번출구", "OO역 3번출구"
    private static final Pattern EXIT_NAME = Pattern.compile("^(\\S+역)\\s*(.*?)\\s*(\\d+(?:-\\d+)?)번\\s*출구$");

    private final KakaoLocalClient kakaoLocalClient;

    public Optional<SubwayExit> findNearest(Double latitude, Double longitude) {
        if (latitude == null || longitude == null) {
            return Optional.empty();
        }
        List<KakaoLocalResDTO.Place> places;
        try {
            places = kakaoLocalClient.searchKeywordNearby(EXIT_QUERY, latitude, longitude,
                    MAX_DISTANCE_METERS);
        } catch (ExternalException e) {
            if (e.getErrorCode() == ExternalErrorCode.SERVICE_KEY_MISSING) {
                log.debug("[Subway] 카카오 REST API 키가 없어 지하철 출구를 조회하지 않음");
            } else {
                log.warn("[Subway] 지하철 출구 조회 실패: lat={}, lng={}, reason={}", latitude, longitude, e.getMessage());
            }
            return Optional.empty();
        }
        return nearest(places);
    }

    // 결과는 가까운 순. 환승역은 같은 출구가 호선별로 따로 오므로 호선을 모음
    static Optional<SubwayExit> nearest(List<KakaoLocalResDTO.Place> places) {
        List<ParsedExit> exits = places.stream()
                .filter(place -> place.categoryName() != null && place.categoryName().endsWith(EXIT_CATEGORY))
                .filter(place -> place.distance() != null && place.distance() <= MAX_DISTANCE_METERS)
                .map(SubwayExitFinder::parse)
                .flatMap(Optional::stream)
                .toList();
        if (exits.isEmpty()) {
            return Optional.empty();
        }

        ParsedExit nearest = exits.getFirst();
        List<String> lines = new ArrayList<>();
        exits.stream()
                .filter(exit -> exit.stationName().equals(nearest.stationName()) && exit.exitNo().equals(nearest.exitNo()))
                .filter(exit -> exit == nearest || isNear(exit, nearest))
                .map(ParsedExit::line)
                .filter(Objects::nonNull)
                .filter(line -> !lines.contains(line))
                .forEach(lines::add);
        return Optional.of(new SubwayExit(nearest.stationName(), List.copyOf(lines), nearest.exitNo(),
                nearest.distanceMeters()));
    }

    private static Optional<ParsedExit> parse(KakaoLocalResDTO.Place place) {
        if (place.placeName() == null) {
            return Optional.empty();
        }
        Matcher matcher = EXIT_NAME.matcher(place.placeName());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        String line = matcher.group(2).isBlank() ? null : matcher.group(2);
        return Optional.of(new ParsedExit(matcher.group(1), line, matcher.group(3), place.distance(),
                place.latitude(), place.longitude()));
    }

    // 좌표를 모르면 같은 출구인지 알 수 없으므로 합치지 않음
    private static boolean isNear(ParsedExit a, ParsedExit b) {
        if (a.latitude() == null || a.longitude() == null || b.latitude() == null || b.longitude() == null) {
            return false;
        }
        double dLat = Math.toRadians(b.latitude() - a.latitude());
        double dLng = Math.toRadians(b.longitude() - a.longitude());
        double h = Math.pow(Math.sin(dLat / 2), 2)
                + Math.cos(Math.toRadians(a.latitude())) * Math.cos(Math.toRadians(b.latitude()))
                * Math.pow(Math.sin(dLng / 2), 2);
        return 2 * EARTH_RADIUS_METERS * Math.asin(Math.min(1, Math.sqrt(h))) <= SAME_EXIT_METERS;
    }

    private record ParsedExit(String stationName, String line, String exitNo, int distanceMeters,
                              Double latitude, Double longitude) {
    }
}
