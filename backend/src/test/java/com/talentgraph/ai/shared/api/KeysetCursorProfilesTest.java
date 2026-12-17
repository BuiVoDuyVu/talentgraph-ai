package com.talentgraph.ai.shared.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class KeysetCursorProfilesTest {

    private static final String PROPERTY = "app.cursor.hmac-key";
    private static final String PLACEHOLDER = "  CHANGE_ME_LOCAL_CURSOR_HMAC_KEY  ";
    private static final String ROUTE = "/api/v1/search/jobs";

    @Test
    void deniesMissingKeyForMixedActiveProfilesEvenWithLocalDefaults() {
        var env = new MockEnvironment();
        env.setDefaultProfiles("local");
        env.setActiveProfiles("prod", "test");

        assertThatIllegalStateException().isThrownBy(() -> new KeysetCursor(new ObjectMapper(), env));
    }

    @Test
    void deniesPlaceholderForMixedDefaultProfiles() {
        var env = new MockEnvironment().withProperty(PROPERTY, PLACEHOLDER);
        env.setDefaultProfiles("prod", "postgres-it");

        assertThatIllegalStateException().isThrownBy(() -> new KeysetCursor(new ObjectMapper(), env));
    }

    @Test
    void deniesMissingKeyForSpringDefaultAndEmptyProfiles() {
        var springDefault = new MockEnvironment();
        assertThatIllegalStateException().isThrownBy(() ->
            new KeysetCursor(new ObjectMapper(), springDefault)
        );

        var emptyDefaults = new MockEnvironment();
        emptyDefaults.setDefaultProfiles();
        assertThatIllegalStateException().isThrownBy(() ->
            new KeysetCursor(new ObjectMapper(), emptyDefaults)
        );
    }

    @Test
    void usesAnEphemeralKeyForLocalDefaultsWithAPlaceholder() {
        var env = new MockEnvironment().withProperty(PROPERTY, PLACEHOLDER);
        env.setDefaultProfiles("local", "postgres-it");
        var first = new KeysetCursor(new ObjectMapper(), env);
        var second = new KeysetCursor(new ObjectMapper(), env);
        String cursor = issue(first);

        assertThat(read(first, cursor)).isEqualTo("key-1");
        assertThatThrownBy(() -> read(second, cursor)).isInstanceOfSatisfying(ApiException.class, failure ->
            assertThat(failure.code()).isEqualTo(ApiErrorCode.INVALID_CURSOR)
        );
    }

    @Test
    void retainsConfiguredSigningAcrossInstancesForMixedActiveProfiles() {
        var env = new MockEnvironment().withProperty(PROPERTY, "test-ephemeral-cursor-key");
        env.setActiveProfiles("prod", "test");
        var first = new KeysetCursor(new ObjectMapper(), env);
        var second = new KeysetCursor(new ObjectMapper(), env);

        assertThat(read(second, issue(first))).isEqualTo("key-1");
    }

    private static String issue(KeysetCursor cursor) {
        return cursor.encode("CANDIDATE:a1", ROUTE, "filters", "id:asc", "v1", "key-1");
    }

    private static String read(KeysetCursor cursor, String token) {
        return cursor.decode(token, "CANDIDATE:a1", ROUTE, "filters", "id:asc", "v1");
    }
}
