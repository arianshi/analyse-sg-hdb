package io.github.arianshi.hdb;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings for how the application may be reached. Kept apart from {@link AppProperties} so that record stays as it is.
 *
 * @param originSecret the value CloudFront sends in {@code X-Origin-Verify}; when blank, the check is off
 */
@ConfigurationProperties("app.security")
public record SecurityProperties(@DefaultValue("") String originSecret) {}
