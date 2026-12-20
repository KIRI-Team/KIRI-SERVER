package com.kiri.server.domain.external.client.kakao.dto;

public class KakaoLocalResDTO {

    // distance: 요청 좌표에서 장소까지 직선거리(m)
    public record Place(
            String placeName,
            String categoryName,
            Integer distance,
            Double latitude,
            Double longitude
    ) {
    }
}
