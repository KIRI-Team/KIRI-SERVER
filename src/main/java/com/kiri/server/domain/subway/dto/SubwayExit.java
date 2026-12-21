package com.kiri.server.domain.subway.dto;

import java.util.List;

// lines: 같은 출구를 쓰는 호선. 카카오 장소명에 호선이 없으면 빈 목록
public record SubwayExit(
        String stationName,
        List<String> lines,
        String exitNo,
        int distanceMeters
) {
}
