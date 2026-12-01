package com.talentgraph.ai.administration;

import com.talentgraph.ai.identity.AccountModerationPort;
import com.talentgraph.ai.identity.ActorRole;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.KeysetCursor;
import com.talentgraph.ai.shared.api.PageResponse;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdministrationService {
    public static final Set<String> DISABLE_REASONS = Set.of("POLICY_VIOLATION", "SYNTHETIC_CHECK_FAILED");

    public record AccountControlView(UUID accountId, ActorRole role, boolean enabled, long sessionEpoch) {}
    public record AccountResultView(UUID accountId, ActorRole role, boolean enabled, long sessionEpoch, UUID auditId) {}

    private final AccountModerationPort accounts;
    private final AuditTrailService audit;
    private final KeysetCursor cursors;

    public AdministrationService(AccountModerationPort accounts, AuditTrailService audit, KeysetCursor cursors) {
        this.accounts = accounts;
        this.audit = audit;
        this.cursors = cursors;
    }

    @Transactional(readOnly = true)
    public PageResponse<AccountControlView> listAccounts(AuthenticatedPrincipal admin, String cursor, Integer rawLimit) {
        int limit = PageResponse.parseLimit(rawLimit);
        String scope = "ADMIN:" + admin.accountId();
        String route = "/api/v1/admin/moderation/accounts";
        String filtersHash = KeysetCursor.sha256Hex("all");
        String afterKey = cursors.decode(cursor, scope, route, filtersHash, "id:asc", "v1");
        UUID afterId = null;
        if (afterKey != null) {
            try {
                afterId = UUID.fromString(afterKey);
            } catch (IllegalArgumentException invalid) {
                throw new ApiException(ApiErrorCode.INVALID_CURSOR, null);
            }
        }
        var rows = accounts.listAccounts(afterId, limit + 1);
        boolean hasMore = rows.size() > limit;
        var sliced = hasMore ? rows.subList(0, limit) : rows;
        List<AccountControlView> items = sliced.stream()
                .map(s -> new AccountControlView(s.accountId(), s.role(), s.enabled(), s.sessionEpoch()))
                .toList();
        String nextCursor = hasMore
                ? cursors.encode(scope, route, filtersHash, "id:asc", "v1", items.getLast().accountId().toString())
                : null;
        return new PageResponse<>(items, new PageResponse.PageMeta(limit, hasMore, nextCursor));
    }

    @Transactional
    public AccountResultView moderateAccount(AuthenticatedPrincipal admin, UUID accountId,
                                             boolean enabled, long expectedSessionEpoch,
                                             String reasonCode, UUID correlationId) {
        if (enabled) {
            if (!"ACCESS_RESTORED".equals(reasonCode)) {
                throw ApiException.invalidField("reasonCode");
            }
        } else {
            if (!DISABLE_REASONS.contains(reasonCode)) {
                throw ApiException.invalidField("reasonCode");
            }
        }
        var updated = accounts.toggleEnabled(admin, accountId, enabled, expectedSessionEpoch);
        String action = enabled ? "ACCOUNT_ENABLED" : "ACCOUNT_DISABLED";
        UUID auditId = audit.recordEvent(action, reasonCode, correlationId, admin.accountId(), "ACCOUNT", accountId);
        return new AccountResultView(updated.accountId(), updated.role(), updated.enabled(), updated.sessionEpoch(), auditId);
    }
}
