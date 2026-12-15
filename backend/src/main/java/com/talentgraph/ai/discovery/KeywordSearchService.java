package com.talentgraph.ai.discovery;

import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.Hit;
import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.Key;
import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.ProfileRow;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.ContractValidation;
import com.talentgraph.ai.shared.api.KeysetCursor;
import com.talentgraph.ai.shared.ports.CompanyScopeAuthorizer;
import com.talentgraph.ai.shared.ports.ProfileProjectionReader;
import com.talentgraph.ai.shared.ports.ProfileProjectionReader.ProfileProjection;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class KeywordSearchService {

    private static final String JOB_ROUTE = "/api/v1/search/jobs";
    private static final String PROFILE_ROUTE = "/api/v1/companies/{companyId}/search/profiles";
    private static final String CURSOR_VERSION = "v1";

    private final JdbcKeywordSearchRepository repository;
    private final CompanyScopeAuthorizer companies;
    private final ProfileProjectionReader projections;
    private final KeysetCursor cursors;
    private final ObjectProvider<PlatformTransactionManager> transactions;

    KeywordSearchService(
        JdbcKeywordSearchRepository repository,
        CompanyScopeAuthorizer companies,
        ProfileProjectionReader projections,
        KeysetCursor cursors,
        ObjectProvider<PlatformTransactionManager> transactions
    ) {
        this.repository = repository;
        this.companies = companies;
        this.projections = projections;
        this.cursors = cursors;
        this.transactions = transactions;
    }

    KeywordSearchResponse<JobPublic> jobs(
        AuthenticatedPrincipal principal,
        Map<String, String[]> parameters
    ) {
        UUID accountId = principal.accountId();
        return inSnapshot(() -> {
            if (!repository.hasLiveProfile(accountId)) throw new ApiException(
                ApiErrorCode.INVALID_STATE,
                null
            );
            var filters = SearchFilters.parse(parameters, true);
            var scope = new CursorScope("CANDIDATE:" + accountId, JOB_ROUTE, filters);
            var page = page(repository.jobs(filters, decode(scope)), scope);
            return KeywordSearchResponse.from(filters, page.values(), page.nextCursor());
        });
    }

    KeywordSearchResponse<ProfileProjection> profiles(
        AuthenticatedPrincipal principal,
        UUID companyId,
        Map<String, String[]> parameters
    ) {
        UUID accountId = principal.accountId();
        return inSnapshot(() -> {
            companies.requireActiveCompanyMember(companyId, accountId);
            var filters = SearchFilters.parse(parameters, false);
            var scope = new CursorScope("COMPANY:" + companyId + ":" + accountId, PROFILE_ROUTE, filters);
            var page = page(repository.profiles(filters, decode(scope)), scope);
            return KeywordSearchResponse.from(filters, hydrate(page.values()), page.nextCursor());
        });
    }

    private List<ProfileProjection> hydrate(List<ProfileRow> rows) {
        if (rows.isEmpty()) return List.of();
        var skills = projections.loadSupportedSkillsByProfile(rows.stream().map(ProfileRow::id).toList());
        return rows
            .stream()
            .map(row ->
                ProfileProjectionPort.sanitizeProjection(
                    row.id(),
                    row.headline(),
                    row.location(),
                    row.experienceBand(),
                    skills.getOrDefault(row.id(), List.of())
                )
            )
            .toList();
    }

    private <T> T inSnapshot(Supplier<T> work) {
        try {
            PlatformTransactionManager manager = transactions.getIfAvailable();
            if (manager == null) throw ApiException.keywordSearchUnavailable();
            var snapshot = new TransactionTemplate(manager);
            snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
            snapshot.setReadOnly(true);
            return snapshot.execute(status -> work.get());
        } catch (DataAccessException | TransactionException failure) {
            throw ApiException.keywordSearchUnavailable();
        }
    }

    private <T> Results<T> page(List<Hit<T>> hits, CursorScope scope) {
        int limit = scope.filters().limit();
        var visible = hits.size() > limit ? hits.subList(0, limit) : hits;
        String next = hits.size() > limit ? encode(scope, visible.getLast().key()) : null;
        return new Results<>(visible.stream().map(Hit::value).toList(), next);
    }

    private String encode(CursorScope scope, Key key) {
        String keyValue = scope.ranked() ? key.rank().toPlainString() + "|" + key.id() : key.id().toString();
        return cursors.encode(
            scope.subject(),
            scope.route(),
            scope.filters().filtersHash(),
            scope.sort(),
            CURSOR_VERSION,
            keyValue
        );
    }

    private Key decode(CursorScope scope) {
        String value = cursors.decode(
            scope.filters().cursor(),
            scope.subject(),
            scope.route(),
            scope.filters().filtersHash(),
            scope.sort(),
            CURSOR_VERSION
        );
        if (value == null) return null;
        try {
            if (!scope.ranked()) return new Key(ContractValidation.parseUuidParam(value, "cursor"), null);
            String[] parts = value.split("\\|", -1);
            if (parts.length != 2 || !parts[0].matches("[0-9]{1,16}\\.[0-9]{6}")) {
                throw new ApiException(ApiErrorCode.INVALID_CURSOR, null);
            }
            return new Key(ContractValidation.parseUuidParam(parts[1], "cursor"), new BigDecimal(parts[0]));
        } catch (ApiException malformed) {
            throw new ApiException(ApiErrorCode.INVALID_CURSOR, null);
        }
    }

    private record Results<T>(List<T> values, String nextCursor) {}

    private record CursorScope(String subject, String route, SearchFilters filters) {
        boolean ranked() {
            return filters.query() != null;
        }

        String sort() {
            return ranked() ? "fts_rank:desc,id:asc" : "id:asc";
        }
    }
}
