package com.talentgraph.ai.resumes.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class ExtractionOperationKeyTest {

    private static final UUID JOB = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final String KEY_PROPERTY = "app.ai.operation-key-hmac-key";

    @Test
    void derivesStableDomainSeparatedUuidAndAddsAttemptOrdinal() {
        var keys = configured("synthetic-operation-test");
        var token = keys.forAttempt(JOB, 1);
        String uuid = token.split(":")[0];
        assertThat(token)
            .isEqualTo("c74916c1-c6ad-4c7a-bfe2-7bb46dab3d1d:1")
            .isEqualTo(configured("synthetic-operation-test").forAttempt(JOB, 1))
            .doesNotContain(JOB.toString())
            .endsWith(":1");
        assertThat(UUID.fromString(uuid).variant()).isEqualTo(2);
        assertThat(UUID.fromString(uuid).version()).isEqualTo(4);
        assertThat(keys.forAttempt(JOB, 2)).isEqualTo(uuid + ":2");
        assertThat(keys.forAttempt(UUID.randomUUID(), 1)).isNotEqualTo(token);
        assertThat(configured("other-synthetic-operation-test").forAttempt(JOB, 1)).isNotEqualTo(token);
    }

    @Test
    void usesEphemeralKeysLocallyAndRequiresConfigurationOutsideLocalProfiles() {
        var env = new MockEnvironment();
        assertThatThrownBy(() -> new ExtractionOperationKey(env)).isInstanceOf(IllegalStateException.class);
        env.setActiveProfiles("postgres-it");
        var first = new ExtractionOperationKey(env);
        var second = new ExtractionOperationKey(env);
        String attempt = first.forAttempt(JOB, 1);
        assertThat(first.forAttempt(JOB, 1)).isEqualTo(attempt).isNotEqualTo(second.forAttempt(JOB, 1));
    }

    @Test
    void rejectsEphemeralKeyInMixedProfiles() {
        var env = new MockEnvironment();
        env.setActiveProfiles("prod", "test");
        assertThatThrownBy(() -> new ExtractionOperationKey(env)).isInstanceOf(IllegalStateException.class);
        env.setActiveProfiles();
        env.setDefaultProfiles("prod", "test");
        assertThatThrownBy(() -> new ExtractionOperationKey(env)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsWhitespacePaddedPlaceholderInNonLocalProfile() {
        var env = new MockEnvironment().withProperty(KEY_PROPERTY, "  CHANGE_ME_LOCAL_OPKEY_HMAC_KEY  ");
        env.setActiveProfiles("prod");
        assertThatThrownBy(() -> new ExtractionOperationKey(env)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsMissingJobIdAndNonPositiveAttempts() {
        var keys = configured("synthetic-operation-test");
        assertThatThrownBy(() -> keys.forAttempt(null, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> keys.forAttempt(JOB, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> keys.forAttempt(JOB, -1)).isInstanceOf(IllegalArgumentException.class);
    }

    private static ExtractionOperationKey configured(String key) {
        return new ExtractionOperationKey(new MockEnvironment().withProperty(KEY_PROPERTY, key));
    }
}
