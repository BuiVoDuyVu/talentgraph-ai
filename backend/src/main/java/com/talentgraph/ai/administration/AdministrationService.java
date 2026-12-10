package com.talentgraph.ai.administration;

import com.talentgraph.ai.identity.AccountModerationPort;
import com.talentgraph.ai.identity.ActorRole;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.recruitment.RecruitmentModels.*;
import com.talentgraph.ai.recruitment.RecruitmentModerationPort;
import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.KeysetCursor;
import com.talentgraph.ai.shared.api.PageResponse;
import com.talentgraph.ai.shared.ports.AiUsageAdminPort;
import com.talentgraph.ai.shared.ports.AiUsageAdminPort.CostEntry;
import com.talentgraph.ai.shared.ports.ScreeningAdminPort;
import com.talentgraph.ai.shared.ports.ScreeningAdminPort.ScreeningReviewItem;
import com.talentgraph.ai.shared.ports.ScreeningAdminPort.ScreeningSummary;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdministrationService {

    public static final Set<String> DISABLE_REASONS = Set.of("POLICY_VIOLATION", "SYNTHETIC_CHECK_FAILED");

    public record AccountControlView(UUID accountId, ActorRole role, boolean enabled, long sessionEpoch) {}

    public record AccountResultView(
        UUID accountId,
        ActorRole role,
        boolean enabled,
        long sessionEpoch,
        UUID auditId
    ) {}

    public record CompanyResultView(
        UUID companyId,
        String name,
        boolean enabled,
        long revision,
        UUID auditId
    ) {}

    public record JobModerationResultView(
        UUID jobId,
        String state,
        long rowRevision,
        long contentRevision,
        Long clearedContentRevision,
        UUID auditId
    ) {}

    private final AccountModerationPort accounts;
    private final RecruitmentModerationPort recruitment;
    private final AuditTrailService audit;
    private final ScreeningAdminPort screening;
    private final AiUsageAdminPort aiUsage;
    private final KeysetCursor cursors;

    public AdministrationService(
        AccountModerationPort accounts,
        RecruitmentModerationPort recruitment,
        AuditTrailService audit,
        ScreeningAdminPort screening,
        KeysetCursor cursors,
        @Lazy AiUsageAdminPort aiUsage
    ) {
        this.accounts = accounts;
        this.recruitment = recruitment;
        this.audit = audit;
        this.screening = screening;
        this.aiUsage = aiUsage;
        this.cursors = cursors;
    }

    @Transactional(readOnly = true)
    public PageResponse<AccountControlView> listAccounts(
        AuthenticatedPrincipal admin,
        String cursor,
        Integer rawLimit
    ) {
        int limit = PageResponse.parseLimit(rawLimit);
        String scope = "ADMIN:" + admin.accountId();
        String route = "/api/v1/admin/moderation/accounts";
        String filtersHash = KeysetCursor.sha256Hex("all");
        UUID afterId = decodeUuidCursor(cursor, scope, route, filtersHash);
        var rows = accounts.listAccounts(afterId, limit + 1);
        boolean hasMore = rows.size() > limit;
        var sliced = hasMore ? rows.subList(0, limit) : rows;
        List<AccountControlView> items = sliced
            .stream()
            .map(s -> new AccountControlView(s.accountId(), s.role(), s.enabled(), s.sessionEpoch()))
            .toList();
        String nextCursor = hasMore
            ? cursors.encode(
                scope,
                route,
                filtersHash,
                "id:asc",
                "v1",
                items.getLast().accountId().toString()
            )
            : null;
        return new PageResponse<>(items, new PageResponse.PageMeta(limit, hasMore, nextCursor));
    }

    @Transactional
    public AccountResultView moderateAccount(
        AuthenticatedPrincipal admin,
        UUID accountId,
        boolean enabled,
        long expectedSessionEpoch,
        String reasonCode,
        UUID correlationId
    ) {
        validateEnableToggleReason(enabled, reasonCode);
        var updated = accounts.toggleEnabled(admin, accountId, enabled, expectedSessionEpoch);
        String action = enabled ? "ACCOUNT_ENABLED" : "ACCOUNT_DISABLED";
        UUID auditId = audit.recordEvent(
            action,
            reasonCode,
            correlationId,
            admin.accountId(),
            "ACCOUNT",
            accountId
        );
        return new AccountResultView(
            updated.accountId(),
            updated.role(),
            updated.enabled(),
            updated.sessionEpoch(),
            auditId
        );
    }

    @Transactional(readOnly = true)
    public PageResponse<CompanyControlView> listCompanies(
        AuthenticatedPrincipal admin,
        String cursor,
        Integer rawLimit
    ) {
        int limit = PageResponse.parseLimit(rawLimit);
        String scope = "ADMIN:" + admin.accountId();
        String route = "/api/v1/admin/moderation/companies";
        String filtersHash = KeysetCursor.sha256Hex("all");
        UUID afterId = decodeUuidCursor(cursor, scope, route, filtersHash);
        var rows = recruitment.listCompaniesForAdmin(afterId, limit + 1);
        boolean hasMore = rows.size() > limit;
        var pageItems = hasMore ? rows.subList(0, limit) : rows;
        String nextCursor = hasMore
            ? cursors.encode(
                scope,
                route,
                filtersHash,
                "id:asc",
                "v1",
                pageItems.getLast().companyId().toString()
            )
            : null;
        return new PageResponse<>(pageItems, new PageResponse.PageMeta(limit, hasMore, nextCursor));
    }

    @Transactional
    public CompanyResultView moderateCompany(
        AuthenticatedPrincipal admin,
        UUID companyId,
        boolean enabled,
        long expectedRevision,
        String reasonCode,
        UUID correlationId
    ) {
        validateEnableToggleReason(enabled, reasonCode);
        var updated = recruitment.toggleCompanyEnabled(admin, companyId, enabled, expectedRevision);
        String action = enabled ? "COMPANY_ENABLED" : "COMPANY_DISABLED";
        UUID auditId = audit.recordEvent(
            action,
            reasonCode,
            correlationId,
            admin.accountId(),
            "COMPANY",
            companyId
        );
        return new CompanyResultView(
            updated.companyId(),
            updated.name(),
            updated.enabled(),
            updated.revision(),
            auditId
        );
    }

    @Transactional(readOnly = true)
    public PageResponse<JobView> listJobs(
        AuthenticatedPrincipal admin,
        String stateFilter,
        String cursor,
        Integer rawLimit
    ) {
        int limit = PageResponse.parseLimit(rawLimit);
        String scope = "ADMIN:" + admin.accountId();
        String route = "/api/v1/admin/moderation/jobs";
        String filtersHash = KeysetCursor.sha256Hex(stateFilter == null ? "all" : stateFilter);
        UUID afterId = decodeUuidCursor(cursor, scope, route, filtersHash);
        var rows = recruitment.listJobsForAdmin(stateFilter, afterId, limit + 1);
        boolean hasMore = rows.size() > limit;
        var pageItems = hasMore ? rows.subList(0, limit) : rows;
        String nextCursor = hasMore
            ? cursors.encode(
                scope,
                route,
                filtersHash,
                "id:asc",
                "v1",
                pageItems.getLast().jobId().toString()
            )
            : null;
        return new PageResponse<>(pageItems, new PageResponse.PageMeta(limit, hasMore, nextCursor));
    }

    @Transactional
    public JobModerationResultView clearJob(
        AuthenticatedPrincipal admin,
        UUID jobId,
        long expectedRevision,
        long contentRevision,
        String reasonCode,
        UUID correlationId
    ) {
        if (!"CONTENT_REVIEW_CLEARED".equals(reasonCode)) {
            throw ApiException.invalidField("reasonCode");
        }
        var outcome = recruitment.clearJob(admin, jobId, expectedRevision, contentRevision);
        UUID auditId = audit.recordEvent(
            "JOB_CLEARED",
            reasonCode,
            correlationId,
            admin.accountId(),
            "JOB",
            jobId
        );
        return new JobModerationResultView(
            outcome.jobId(),
            outcome.state(),
            outcome.rowRevision(),
            outcome.contentRevision(),
            outcome.clearedContentRevision(),
            auditId
        );
    }

    @Transactional
    public JobModerationResultView suppressJob(
        AuthenticatedPrincipal admin,
        UUID jobId,
        long expectedRevision,
        long contentRevision,
        String reasonCode,
        UUID correlationId
    ) {
        if (!DISABLE_REASONS.contains(reasonCode)) {
            throw ApiException.invalidField("reasonCode");
        }
        var outcome = recruitment.suppressJob(admin, jobId, expectedRevision, contentRevision);
        UUID auditId = audit.recordEvent(
            "JOB_SUPPRESSED",
            reasonCode,
            correlationId,
            admin.accountId(),
            "JOB",
            jobId
        );
        return new JobModerationResultView(
            outcome.jobId(),
            outcome.state(),
            outcome.rowRevision(),
            outcome.contentRevision(),
            outcome.clearedContentRevision(),
            auditId
        );
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ScreeningSummary getScreeningSummary() {
        return screening.getScreeningSummary();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AiUsageSummaryView getAiUsage() {
        return AiUsageSummaryView.from(aiUsage.readBudget(), screening.getScreeningSummary());
    }

    @Transactional(readOnly = true)
    public PageResponse<CostEntry> listAiUsageEntries(
        AuthenticatedPrincipal admin,
        String cursor,
        Integer limit
    ) {
        return aiUsage.listEntries(admin.accountId(), cursor, limit);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<ScreeningReviewItem> listScreeningReviewQueue(
        AuthenticatedPrincipal admin,
        String statusFilter,
        String cursor,
        Integer rawLimit
    ) {
        return screening.listReviewQueue(admin.accountId(), statusFilter, cursor, rawLimit);
    }

    @Transactional
    public ScreeningReviewItem decideScreening(
        AuthenticatedPrincipal admin,
        UUID resumeId,
        UUID expectedProcessingJobId,
        String decision,
        String reasonCode,
        UUID correlationId
    ) {
        // Canonical TG-005 lock order: account (FOR SHARE) -> session (FOR SHARE) BEFORE Resumes locks.
        accounts.requireLiveUnderLock(admin, false);
        return screening.decideScreeningUnderLock(
            admin.accountId(),
            resumeId,
            expectedProcessingJobId,
            decision,
            reasonCode,
            correlationId
        );
    }

    private static void validateEnableToggleReason(boolean enabled, String reasonCode) {
        if (enabled) {
            if (!"ACCESS_RESTORED".equals(reasonCode)) {
                throw ApiException.invalidField("reasonCode");
            }
        } else if (!DISABLE_REASONS.contains(reasonCode)) {
            throw ApiException.invalidField("reasonCode");
        }
    }

    private UUID decodeUuidCursor(String cursor, String scope, String route, String filtersHash) {
        String afterKey = cursors.decode(cursor, scope, route, filtersHash, "id:asc", "v1");
        if (afterKey == null) {
            return null;
        }
        try {
            return UUID.fromString(afterKey);
        } catch (IllegalArgumentException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_CURSOR, null);
        }
    }
}
