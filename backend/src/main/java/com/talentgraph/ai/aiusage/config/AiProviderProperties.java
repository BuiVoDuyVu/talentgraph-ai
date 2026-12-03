package com.talentgraph.ai.aiusage.config;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Validated configuration for AI provider transport, tiering, and explicitly verified tariff rates.
 * All paid tariff rates default to {@code null} so paid dispatch fails closed until exact provider
 * pricing is verified and explicitly configured (TG-007, ADR-013, ADR-015).
 */
@ConfigurationProperties("app.ai.provider")
public record AiProviderProperties(
    @DefaultValue("https://api.openai.com") String apiBaseUrl,
    @DefaultValue("25000") int requestTimeoutMs,
    @DefaultValue("32768") int maxResponseBytes,
    @DefaultValue("2048") int maxOutputTokens,
    @DefaultValue("false") boolean level3FallbackEnabled,
    @DefaultValue("gpt-4o") String level3Model,
    @DefaultValue("0.10") BigDecimal taxFeeBufferRatio,
    BigDecimal extractionInputRateUsd,
    BigDecimal extractionOutputRateUsd,
    BigDecimal level3InputRateUsd,
    BigDecimal level3OutputRateUsd,
    BigDecimal embeddingInputRateUsd,
    BigDecimal embeddingOutputRateUsd
) {
    public static final int MIN_TIMEOUT_MS = 1_000;
    public static final int MAX_TIMEOUT_MS = 25_000;
    public static final int MIN_RESPONSE_BYTES = 1_024;
    public static final int MAX_RESPONSE_BYTES = 32_768;
    public static final int MIN_OUTPUT_TOKENS = 64;
    public static final int MAX_OUTPUT_TOKENS = 2_048;
    public static final BigDecimal MAX_TAX_FEE_BUFFER_RATIO = new BigDecimal("0.50");

    public AiProviderProperties {
        apiBaseUrl = validateBaseUrl(apiBaseUrl);
        if (requestTimeoutMs < MIN_TIMEOUT_MS || requestTimeoutMs > MAX_TIMEOUT_MS) {
            throw new IllegalArgumentException(
                "app.ai.provider.request-timeout-ms must be in [" +
                    MIN_TIMEOUT_MS +
                    ", " +
                    MAX_TIMEOUT_MS +
                    "]"
            );
        }
        if (maxResponseBytes < MIN_RESPONSE_BYTES || maxResponseBytes > MAX_RESPONSE_BYTES) {
            throw new IllegalArgumentException(
                "app.ai.provider.max-response-bytes must be in [" +
                    MIN_RESPONSE_BYTES +
                    ", " +
                    MAX_RESPONSE_BYTES +
                    "]"
            );
        }
        if (maxOutputTokens < MIN_OUTPUT_TOKENS || maxOutputTokens > MAX_OUTPUT_TOKENS) {
            throw new IllegalArgumentException(
                "app.ai.provider.max-output-tokens must be in [" +
                    MIN_OUTPUT_TOKENS +
                    ", " +
                    MAX_OUTPUT_TOKENS +
                    "]"
            );
        }
        if (level3Model == null || level3Model.isBlank()) {
            throw new IllegalArgumentException("app.ai.provider.level3-model must be non-blank");
        }
        if (
            taxFeeBufferRatio == null ||
            taxFeeBufferRatio.signum() < 0 ||
            taxFeeBufferRatio.scale() > 6 ||
            taxFeeBufferRatio.compareTo(MAX_TAX_FEE_BUFFER_RATIO) > 0
        ) {
            throw new IllegalArgumentException(
                "app.ai.provider.tax-fee-buffer-ratio must be in [0.00, 0.50] with scale <= 6"
            );
        }
        validatePositiveOptionalRate("extraction-input-rate-usd", extractionInputRateUsd);
        validatePositiveOptionalRate("extraction-output-rate-usd", extractionOutputRateUsd);
        validatePositiveOptionalRate("level3-input-rate-usd", level3InputRateUsd);
        validatePositiveOptionalRate("level3-output-rate-usd", level3OutputRateUsd);
        validatePositiveOptionalRate("embedding-input-rate-usd", embeddingInputRateUsd);
        validateNonNegativeOptionalRate("embedding-output-rate-usd", embeddingOutputRateUsd);
    }

    private static String validateBaseUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("app.ai.provider.api-base-url must be non-blank");
        }
        String trimmed = raw.trim();
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException ex) {
            throw new IllegalArgumentException("app.ai.provider.api-base-url is not a valid URI");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"https".equals(scheme) && !"http".equals(scheme)) {
            throw new IllegalArgumentException("app.ai.provider.api-base-url must use https or http scheme");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("app.ai.provider.api-base-url must include a valid host");
        }
        if (uri.getRawUserInfo() != null) {
            throw new IllegalArgumentException(
                "app.ai.provider.api-base-url must not contain embedded credentials"
            );
        }
        String rawAuthority = uri.getRawAuthority();
        if (rawAuthority != null && rawAuthority.endsWith(":")) {
            throw new IllegalArgumentException("app.ai.provider.api-base-url must not contain an empty port");
        }
        int port = uri.getPort();
        if (port != -1 && (port < 1 || port > 65_535)) {
            throw new IllegalArgumentException("app.ai.provider.api-base-url port must be in [1, 65535]");
        }
        if (uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new IllegalArgumentException(
                "app.ai.provider.api-base-url must not contain query or fragment"
            );
        }
        String rawPath = uri.getRawPath();
        if (rawPath != null && !rawPath.isEmpty() && !"/".equals(rawPath)) {
            throw new IllegalArgumentException(
                "app.ai.provider.api-base-url must be an origin without path segments"
            );
        }
        String canonicalHost = host.contains(":") && !host.startsWith("[") ? "[" + host + "]" : host;
        return port == -1 ? scheme + "://" + canonicalHost : scheme + "://" + canonicalHost + ":" + port;
    }

    private static void validatePositiveOptionalRate(String name, BigDecimal rate) {
        if (rate == null) {
            return;
        }
        if (rate.signum() <= 0 || rate.scale() > 12) {
            throw new IllegalArgumentException(
                "app.ai.provider." + name + " must be strictly positive with scale <= 12"
            );
        }
    }

    private static void validateNonNegativeOptionalRate(String name, BigDecimal rate) {
        if (rate == null) {
            return;
        }
        if (rate.signum() < 0 || rate.scale() > 12) {
            throw new IllegalArgumentException(
                "app.ai.provider." + name + " must be non-negative with scale <= 12"
            );
        }
    }
}
