package com.talentgraph.ai.administration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.shared.api.KeysetCursor;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;

class AuditTrailServiceTest {

    private static final String PROPERTY = "app.audit.pseudonym-hmac-key";
    private static final String PLACEHOLDER = "  CHANGE_ME_LOCAL_AUDIT_HMAC_KEY  ";

    private static KeysetCursor cursor() {
        var env = new MockEnvironment().withProperty("app.cursor.hmac-key", "test-cursor-key-for-audit-test");
        return new KeysetCursor(new ObjectMapper(), env);
    }

    @Test
    void deniesMissingKeyForMixedActiveProfilesEvenWithLocalDefaults() {
        var env = new MockEnvironment();
        env.setDefaultProfiles("local");
        env.setActiveProfiles("prod", "local");

        assertThatIllegalStateException().isThrownBy(() ->
            new AuditTrailService(mock(JdbcTemplate.class), cursor(), env)
        );
    }

    @Test
    void deniesPlaceholderForMixedActiveAndDefaultProfiles() {
        var mixedActive = new MockEnvironment().withProperty(PROPERTY, PLACEHOLDER);
        mixedActive.setActiveProfiles("prod", "test");
        assertThatIllegalStateException().isThrownBy(() ->
            new AuditTrailService(mock(JdbcTemplate.class), cursor(), mixedActive)
        );

        var mixedDefault = new MockEnvironment().withProperty(PROPERTY, PLACEHOLDER);
        mixedDefault.setDefaultProfiles("staging", "postgres-it");
        assertThatIllegalStateException().isThrownBy(() ->
            new AuditTrailService(mock(JdbcTemplate.class), cursor(), mixedDefault)
        );
    }

    @Test
    void deniesMissingOrPlaceholderKeyForSpringDefaultAndEmptyProfiles() {
        var springDefault = new MockEnvironment();
        assertThatIllegalStateException().isThrownBy(() ->
            new AuditTrailService(mock(JdbcTemplate.class), cursor(), springDefault)
        );

        var emptyDefaults = new MockEnvironment().withProperty(PROPERTY, PLACEHOLDER);
        emptyDefaults.setDefaultProfiles();
        assertThatIllegalStateException().isThrownBy(() ->
            new AuditTrailService(mock(JdbcTemplate.class), cursor(), emptyDefaults)
        );
    }

    @Test
    void usesEphemeralKeyForPureLocalTestOrPostgresItProfilesWithBlankOrPlaceholderKey() {
        var env = new MockEnvironment().withProperty(PROPERTY, PLACEHOLDER);
        env.setActiveProfiles("local", "postgres-it");
        var first = new AuditTrailService(mock(JdbcTemplate.class), cursor(), env);
        var second = new AuditTrailService(mock(JdbcTemplate.class), cursor(), env);

        UUID id = UUID.randomUUID();
        String tokenFirst = first.opaqueToken("account", id);
        assertThat(tokenFirst)
            .startsWith("account_")
            .hasSize("account_".length() + 24)
            .isEqualTo(first.opaqueToken("account", id));
        assertThat(second.opaqueToken("account", id)).isNotEqualTo(tokenFirst);
    }

    @Test
    void retainsDeterministicConfiguredKeyAcrossInstancesForNonLocalProfiles() {
        var env = new MockEnvironment().withProperty(PROPERTY, "configured-audit-hmac-secret-value");
        env.setActiveProfiles("prod");
        var first = new AuditTrailService(mock(JdbcTemplate.class), cursor(), env);
        var second = new AuditTrailService(mock(JdbcTemplate.class), cursor(), env);

        UUID id = UUID.randomUUID();
        assertThat(first.opaqueToken("company", id))
            .isEqualTo(second.opaqueToken("company", id))
            .startsWith("company_");
    }
}
