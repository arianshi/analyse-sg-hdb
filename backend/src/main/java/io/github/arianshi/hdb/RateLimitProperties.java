package io.github.arianshi.hdb;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Rate limits for the API, from {@code app.rate-limit.*}.
 *
 * @param enabled whether the limits apply
 * @param requestsPerMinute requests per minute per client for the API, except Ask
 * @param askPerMinute Ask runs per minute per client
 */
@ConfigurationProperties("app.rate-limit")
public record RateLimitProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("60") int requestsPerMinute,
        @DefaultValue("5") int askPerMinute) {}
