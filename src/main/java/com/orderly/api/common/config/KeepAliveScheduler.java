package com.orderly.api.common.config;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Periodically pings the public health URL (e.g. Render external URL) to reduce
 * free-tier cold starts when external cron monitoring is not configured.
 */
@Slf4j
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "app.keep-alive", name = "enabled", havingValue = "true", matchIfMissing = true)
public class KeepAliveScheduler {

    private final String healthUrl;
    private final HttpClient httpClient;

    public KeepAliveScheduler(@Value("${app.keep-alive.url:}") String configuredUrl) {
        this.healthUrl = resolveHealthUrl(configuredUrl);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        if (this.healthUrl != null) {
            log.info("Keep-alive scheduler enabled target={}", this.healthUrl);
        }
    }

    @Scheduled(
            fixedDelayString = "${app.keep-alive.interval-ms:600000}",
            initialDelayString = "${app.keep-alive.initial-delay-ms:120000}"
    )
    public void pingSelf() {
        if (healthUrl == null) {
            return;
        }
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(healthUrl))
                    .timeout(Duration.ofSeconds(15))
                    .GET()
                    .build();
            HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
            log.debug("Keep-alive ping target={} status={}", healthUrl, response.statusCode());
        } catch (Exception ex) {
            log.warn("Keep-alive ping failed target={} error={}", healthUrl, ex.getMessage());
        }
    }

    private String resolveHealthUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim().replaceAll("/+$", "");
        if (trimmed.endsWith("/api/v1/health") || trimmed.endsWith("/actuator/health")) {
            return trimmed;
        }
        return trimmed + "/api/v1/health";
    }
}
