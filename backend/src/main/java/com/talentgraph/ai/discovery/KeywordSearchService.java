package com.talentgraph.ai.discovery;

import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.Hit;
import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.Key;
import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.ProfileRow;
import com.talentgraph.ai.discovery.SearchCursor.Continuation;
import com.talentgraph.ai.discovery.SearchCursor.Scope;
import com.talentgraph.ai.discovery.SemanticQueryEmbedding.Model;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.identity.LiveSessionReader;
import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.ports.CompanyScopeAuthorizer;
import com.talentgraph.ai.shared.ports.ProfileProjectionReader;
import com.talentgraph.ai.shared.ports.ProfileProjectionReader.ProfileProjection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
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

    private final JdbcKeywordSearchRepository keyword;
    private final JdbcSemanticSearchRepository semantic;
    private final CompanyScopeAuthorizer companies;
    private final ProfileProjectionReader projections;
    private final LiveSessionReader sessions;
    private final SearchCursor cursors;
    private final SemanticQueryEmbedding embeddings;
    private final ObjectProvider<PlatformTransactionManager> transactions;

    KeywordSearchService(
        JdbcKeywordSearchRepository keyword,
        JdbcSemanticSearchRepository semantic,
        CompanyScopeAuthorizer companies,
        ProfileProjectionReader projections,
        LiveSessionReader sessions,
        SearchCursor cursors,
        SemanticQueryEmbedding embeddings,
        ObjectProvider<PlatformTransactionManager> transactions
    ) {
        this.keyword = keyword;
        this.semantic = semantic;
        this.companies = companies;
        this.projections = projections;
        this.sessions = sessions;
        this.cursors = cursors;
        this.embeddings = embeddings;
        this.transactions = transactions;
    }

    KeywordSearchResponse<JobPublic> jobs(
        AuthenticatedPrincipal principal,
        Map<String, String[]> parameters
    ) {
        UUID accountId = principal.accountId();
        var target = new Target<JobPublic, JobPublic>(
            "CANDIDATE:" + accountId,
            JOB_ROUTE,
            () -> authorizeJobSearch(principal),
            keyword::jobs,
            semantic::jobs,
            semantic::probeJobs,
            Function.identity()
        );
        return search(target, parameters, true);
    }

    KeywordSearchResponse<ProfileProjection> profiles(
        AuthenticatedPrincipal principal,
        UUID companyId,
        Map<String, String[]> parameters
    ) {
        UUID accountId = principal.accountId();
        var target = new Target<ProfileRow, ProfileProjection>(
            "COMPANY:" + companyId + ":" + accountId,
            PROFILE_ROUTE,
            () -> authorizeProfileSearch(principal, companyId),
            keyword::profiles,
            semantic::profiles,
            semantic::probeProfiles,
            this::hydrate
        );
        return search(target, parameters, false);
    }

    private void authorizeJobSearch(AuthenticatedPrincipal principal) {
        sessions.requireLive(principal);
        if (!keyword.hasLiveProfile(principal.accountId())) throw new ApiException(
            ApiErrorCode.INVALID_STATE,
            null
        );
    }

    private void authorizeProfileSearch(AuthenticatedPrincipal principal, UUID companyId) {
        sessions.requireLive(principal);
        companies.requireActiveCompanyMember(companyId, principal.accountId());
    }

    private <T, R> KeywordSearchResponse<R> search(
        Target<T, R> target,
        Map<String, String[]> parameters,
        boolean jobs
    ) {
        try {
            Preparation<R> initial = inSnapshot(() -> prepare(target, parameters, jobs));
            if (initial.keywordPage() != null) return initial.keywordPage();
            return semanticOrFallback(target, initial.scope());
        } catch (DataAccessException | TransactionException unavailable) {
            throw ApiException.keywordSearchUnavailable();
        }
    }

    private <T, R> Preparation<R> prepare(
        Target<T, R> target,
        Map<String, String[]> parameters,
        boolean jobs
    ) {
        target.authorize().run();
        var filters = SearchFilters.parse(parameters, jobs);
        var scope = new Scope(target.subject(), target.route(), filters, null);
        KeywordSearchResponse<R> page = "SEMANTIC_ONLY".equals(filters.mode())
            ? null
            : keywordPage(target, scope, cursors.decode(scope));
        return new Preparation<>(scope, page);
    }

    private <T, R> KeywordSearchResponse<R> semanticOrFallback(Target<T, R> target, Scope keywordScope) {
        Scope semanticScope = embeddings
            .activeModel()
            .map(model ->
                new Scope(keywordScope.subject(), keywordScope.route(), keywordScope.filters(), model)
            )
            .orElse(null);
        Continuation cursor = cursors.preflight(keywordScope, semanticScope);
        if (semanticScope != null) {
            var response = attemptSemantic(target, semanticScope, cursor);
            if (response.isPresent()) return response.get();
        }
        return inSnapshot(() -> {
            target.authorize().run();
            if (cursor.semantic() != null) throw SearchCursor.invalid();
            return keywordPage(target, keywordScope, cursor.fallback());
        });
    }

    private <T, R> Optional<KeywordSearchResponse<R>> attemptSemantic(
        Target<T, R> target,
        Scope scope,
        Continuation cursor
    ) {
        String query = scope.filters().query();
        String vector = query == null ? null : embeddings.encode(query, scope.model()).orElse(null);
        if (query != null && vector == null) return Optional.empty();
        try {
            return inSnapshot(() -> semanticPage(target, scope, cursor, vector));
        } catch (DataAccessException | TransactionException unavailable) {
            return Optional.empty();
        }
    }

    private <T, R> Optional<KeywordSearchResponse<R>> semanticPage(
        Target<T, R> target,
        Scope scope,
        Continuation cursor,
        String vector
    ) {
        target.authorize().run();
        Model model = scope.model();
        if (embeddings.activeModel().filter(model::equals).isEmpty()) return Optional.empty();
        if (cursor.fallback() != null) {
            target.semanticProbe().probe(scope.filters(), model.space(), model.dimensions(), vector);
            throw SearchCursor.invalid();
        }
        var hits = target
            .semantic()
            .fetch(scope.filters(), cursor.semantic(), model.space(), model.dimensions(), vector);
        var page = page(hits, scope);
        var items = target.output().apply(page.values());
        return Optional.of(
            KeywordSearchResponse.semantic(scope.filters(), model.space(), items, page.nextCursor())
        );
    }

    private <T, R> KeywordSearchResponse<R> keywordPage(Target<T, R> target, Scope scope, Key cursor) {
        var page = page(target.keyword().apply(scope.filters(), cursor), scope);
        return KeywordSearchResponse.from(
            scope.filters(),
            target.output().apply(page.values()),
            page.nextCursor()
        );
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
        PlatformTransactionManager manager = transactions.getIfAvailable();
        if (manager == null) throw ApiException.keywordSearchUnavailable();
        var snapshot = new TransactionTemplate(manager);
        snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        snapshot.setReadOnly(true);
        return snapshot.execute(status -> work.get());
    }

    private <T> Results<T> page(List<Hit<T>> hits, Scope scope) {
        int limit = scope.filters().limit();
        var visible = hits.size() > limit ? hits.subList(0, limit) : hits;
        String next = hits.size() > limit ? cursors.encode(scope, visible.getLast().key()) : null;
        return new Results<>(visible.stream().map(Hit::value).toList(), next);
    }

    @FunctionalInterface
    private interface SemanticRead<T> {
        List<Hit<T>> fetch(
            SearchFilters filters,
            Key after,
            String modelSpace,
            int dimensions,
            String vector
        );
    }

    @FunctionalInterface
    private interface SemanticProbe {
        void probe(SearchFilters filters, String modelSpace, int dimensions, String vector);
    }

    private record Target<T, R>(
        String subject,
        String route,
        Runnable authorize,
        BiFunction<SearchFilters, Key, List<Hit<T>>> keyword,
        SemanticRead<T> semantic,
        SemanticProbe semanticProbe,
        Function<List<T>, List<R>> output
    ) {}

    private record Preparation<T>(Scope scope, KeywordSearchResponse<T> keywordPage) {}

    private record Results<T>(List<T> values, String nextCursor) {}
}
