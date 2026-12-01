package com.talentgraph.ai.shared.api;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;

class KeysetCursorAndValidationTest {
    @Test
    void cursorEnforcesHmacIntegrityAndScopeRouteFilterBindings() {
        var env = new MockEnvironment().withProperty("app.cursor.hmac-key", "test-ephemeral-cursor-key");
        var codec = new KeysetCursor(new ObjectMapper(), env);
        String filterHash = KeysetCursor.sha256Hex("all");
        String cursor = codec.encode("ADMIN:a1", "/api/v1/admin/moderation/accounts", filterHash, "id:asc", "v1", "key-1");

        assertThat(codec.decode(cursor, "ADMIN:a1", "/api/v1/admin/moderation/accounts", filterHash, "id:asc", "v1"))
                .isEqualTo("key-1");
        assertThat(codec.decode(null, "ADMIN:a1", "/api/v1/admin/moderation/accounts", filterHash, "id:asc", "v1"))
                .isNull();

        // Explicit blank/empty cursor must fail with 400 INVALID_CURSOR (M-3).
        for (String blank : new String[]{"", " ", "\t"}) {
            assertThatThrownBy(() -> codec.decode(blank, "ADMIN:a1", "/api/v1/admin/moderation/accounts", filterHash, "id:asc", "v1"))
                    .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.INVALID_CURSOR));
        }

        // Scope, route, filter, sort, rankingVersion, or MAC mismatch must fail with 400 INVALID_CURSOR.
        assertThatThrownBy(() -> codec.decode(cursor, "ADMIN:a2", "/api/v1/admin/moderation/accounts", filterHash, "id:asc", "v1"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.INVALID_CURSOR));
        assertThatThrownBy(() -> codec.decode(cursor, "ADMIN:a1", "/api/v1/admin/audit-events", filterHash, "id:asc", "v1"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.INVALID_CURSOR));
        assertThatThrownBy(() -> codec.decode(cursor, "ADMIN:a1", "/api/v1/admin/moderation/accounts",
                KeysetCursor.sha256Hex("other"), "id:asc", "v1"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.INVALID_CURSOR));
        String tampered = cursor.substring(0, cursor.length() - 1) + (cursor.endsWith("A") ? "B" : "A");
        assertThatThrownBy(() -> codec.decode(tampered, "ADMIN:a1", "/api/v1/admin/moderation/accounts", filterHash, "id:asc", "v1"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.INVALID_CURSOR));
        assertThatThrownBy(() -> codec.decode("a".repeat(2049), "ADMIN:a1", "/api/v1/admin/moderation/accounts", filterHash, "id:asc", "v1"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.INVALID_CURSOR));

        // Non-local profile without configured key fails closed on startup.
        assertThatThrownBy(() -> new KeysetCursor(new ObjectMapper(), new MockEnvironment()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void contractValidationEnforcesSafeJsonIntegersExactEnumsQueryParamsAndInstants() {
        assertThat(ContractValidation.parseIfMatchRevision("\"0\"")).isZero();
        assertThat(ContractValidation.parseIfMatchRevision("\"9007199254740991\"")).isEqualTo(9_007_199_254_740_991L);
        assertThat(ContractValidation.formatEtag(7L)).isEqualTo("\"7\"");
        for (String bad : new String[]{null, "", "0", "\"01\"", "\"-1\"", "W/\"1\"", "\"abc\"", "\"9007199254740992\""}) {
            assertThatThrownBy(() -> ContractValidation.parseIfMatchRevision(bad))
                    .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.INVALID_REQUEST));
        }

        // Safe JSON integer ceiling on body revisions (M-2).
        assertThat(ContractValidation.requireNonNegativeLong(LongNode.valueOf(9_007_199_254_740_991L), "expectedRevision"))
                .isEqualTo(9_007_199_254_740_991L);
        assertThatThrownBy(() -> ContractValidation.requireNonNegativeLong(LongNode.valueOf(9_007_199_254_740_992L), "expectedRevision"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.INVALID_VALUE));

        // Exact enum matching without whitespace trimming (M-4).
        assertThat(ContractValidation.requireEnum(TextNode.valueOf("MID"), "experienceBand", Set.of("ENTRY", "MID", "SENIOR")))
                .isEqualTo("MID");
        assertThatThrownBy(() -> ContractValidation.requireEnum(TextNode.valueOf(" MID "), "experienceBand", Set.of("ENTRY", "MID", "SENIOR")))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.INVALID_VALUE));

        // Query param allowlist and single-value check (M-3).
        var validReq = new MockHttpServletRequest();
        validReq.setParameter("limit", "20");
        ContractValidation.requireOnlyQueryParams(validReq, Set.of("limit", "cursor"));

        var unknownReq = new MockHttpServletRequest();
        unknownReq.setParameter("role", "ADMIN");
        assertThatThrownBy(() -> ContractValidation.requireOnlyQueryParams(unknownReq, Set.of("limit", "cursor")))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.INVALID_REQUEST));

        var dupReq = new MockHttpServletRequest();
        dupReq.addParameter("limit", "10");
        dupReq.addParameter("limit", "20");
        assertThatThrownBy(() -> ContractValidation.requireOnlyQueryParams(dupReq, Set.of("limit", "cursor")))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.INVALID_REQUEST));

        // Bounded ISO-8601 instants (H-4).
        assertThat(ContractValidation.parseBoundedOptionalInstant(null, "from")).isNull();
        assertThat(ContractValidation.parseBoundedOptionalInstant("2026-12-01T00:00:00Z", "from"))
                .isEqualTo(Instant.parse("2026-12-01T00:00:00Z"));
        for (String badInstant : new String[]{"", " ", "not-a-date", "+1000000000-01-01T00:00:00Z", "999999-01-01T00:00:00Z", "1969-12-31T23:59:59Z"}) {
            assertThatThrownBy(() -> ContractValidation.parseBoundedOptionalInstant(badInstant, "from"))
                    .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.INVALID_VALUE));
        }

        assertThat(ContractValidation.normalizeText("  Java Engineer  ", "headline", 1, 200)).isEqualTo("Java Engineer");
        assertThatThrownBy(() -> ContractValidation.normalizeText("bad\u0007text", "headline", 1, 200))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.INVALID_VALUE));
        assertThat(PageResponse.parseLimit(null)).isEqualTo(20);
        assertThat(PageResponse.parseLimit(100)).isEqualTo(100);
        assertThatThrownBy(() -> PageResponse.parseLimit(0))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.INVALID_VALUE));
        assertThatThrownBy(() -> PageResponse.parseLimit(101))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ApiErrorCode.INVALID_VALUE));
    }
}
