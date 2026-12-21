package com.kiri.server.domain.external.client.kakao;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "kakao-local")
public record KakaoLocalProperties(
        String baseUrl,
        String restApiKey,
        Duration connectTimeout,
        Duration readTimeout
) {

    public boolean hasRestApiKey() {
        return restApiKey != null && !restApiKey.isBlank();
    }
}
