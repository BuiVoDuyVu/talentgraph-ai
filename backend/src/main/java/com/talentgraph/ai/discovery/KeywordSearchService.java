package com.talentgraph.ai.discovery;

import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.Hit;
import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.Key;
import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.ProfileRow;
import com.talentgraph.ai.discovery.ReciprocalRankFusion.FusedEntry;
import com.talentgraph.ai.discovery.SearchCursor.Continuation;
import com.talentgraph.ai.discovery.SearchCursor.Scope;
import com.talentgraph.ai.discovery.SemanticQueryEmbedding.Model;
import com.talentgraph.ai.discovery.cache.ScopedDiscoveryCache;
import com.talentgraph.ai.discovery.cache.ScopedDiscoveryCache.Ticket;
import com.talentgraph.ai.discovery.cache.SearchPageCodec.Page;
import com.talentgraph.ai.discovery.cache.SearchPageCodec.Ref;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.identity.LiveSessionReader;
import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.ports.CompanyScopeAuthorizer;
import com.talentgraph.ai.shared.ports.ProfileProjectionReader;
import com.talentgraph.ai.shared.ports.ProfileProjectionReader.ProfileProjection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Consumer;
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
    private final SearchProperties searchProperties;
    private final ObjectProvider<PlatformTransactionManager> transactions;

    private final ScopedDiscoveryCache cache;
    private final DiscoveryCacheSnapshot fence;

    KeywordSearchService(
        ScopedDiscoveryCache cache,
        DiscoveryCacheSnapshot fence,
        JdbcKeywordSearchRepository keyword,
        JdbcSemanticSearchRepository semantic,
        CompanyScopeAuthorizer companies,
        ProfileProjectionReader projections,
        LiveSessionReader sessions,
        SearchCursor cursors,
        SemanticQueryEmbedding embeddings,
        SearchProperties searchProperties,
        ObjectProvider<PlatformTransactionManager> transactions
    ) {
        this.cache = cache;
        this.fence = fence;
        this.keyword = keyword;
        this.semantic = semantic;
        this.companies = companies;
        this.projections = projections;
        this.sessions = sessions;
        this.cursors = cursors;
        this.embeddings = embeddings;
        this.searchProperties = searchProperties;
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
            keyword::jobIds,
            keyword::probeJobs,
            keyword::jobsByIds,
            semantic::jobs,
            semantic::jobIds,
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
            keyword::profileIds,
            keyword::probeProfiles,
            keyword::profilesByIds,
            semantic::profiles,
            semantic::profileIds,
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
            return cachedSearch(target, initial.scope(), initial.seq(), jobs);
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
        var scope = Scope.keyword(target.subject(), target.route(), filters);
        KeywordSearchResponse<R> page = !cache.enabled() && "KEYWORD_ONLY".equals(filters.mode())
            ? keywordPage(target, scope, cursors.decode(scope))
            : null;
        return new Preparation<>(scope, page, fence.sequence());
    }

    private Scope rankedScope(Scope base) {
        if ("KEYWORD_ONLY".equals(base.filters().mode())) return base;
        Model model = embeddings.activeModel().orElse(null);
        if (model == null) return base;
        if ("HYBRID".equals(base.filters().mode())) return Scope.hybrid(
            base.subject(),
            base.route(),
            base.filters(),
            model,
            searchProperties.hybridPoolSize()
        );
        return Scope.semantic(base.subject(), base.route(), base.filters(), model);
    }

    private Continuation preflight(Scope base, Scope active) {
        if (active.mode() == SearchCursor.Mode.KEYWORD) return new Continuation(
            null,
            null,
            cursors.decode(base)
        );
        if (active.mode() == SearchCursor.Mode.HYBRID) return cursors.preflightHybrid(base, active);
        return cursors.preflight(base, active);
    }

    private Ticket pageKey(Scope scope, Continuation cursor, long seq, boolean jobs) {
        if (seq < 0 || !cache.enabled()) return null;
        if (scope.model() != null && (cursor.fallback() != null || !embeddings.mockOnly())) return null;
        if (scope.model() == null && !"KEYWORD_ONLY".equals(scope.filters().mode())) return null;
        SearchFilters filters = scope.filters();
        String request = String.join(
            "\0",
            scope.route(),
            scope.mode().name(),
            scope.hash(),
            scope.version(),
            Integer.toString(filters.limit()),
            java.util.Objects.toString(filters.cursor(), "")
        );
        return cache.search(scope.subject(), jobs, seq, request);
    }

    private <T, R> KeywordSearchResponse<R> cachedSearch(
        Target<T, R> target,
        Scope base,
        long seq,
        boolean jobs
    ) {
        Scope scope = rankedScope(base);
        Continuation cursor = preflight(base, scope);
        Ticket ticket = pageKey(scope, cursor, seq, jobs);
        Optional<Page> cached = ticket == null ? Optional.empty() : cache.page(ticket);
        if (cached.isPresent()) {
            var hit = inSnapshot(() -> restore(target, scope, seq, jobs, cached.get()));
            if (hit.isPresent()) return hit.get();
            // A rejected page may belong to a previous cursor. Recompute without reusing its vector.
            ticket = null;
        }
        var loaded = fetch(target, scope, cursor, cached.isPresent() ? -1 : seq, ticket, jobs);
        if (loaded.isPresent()) {
            var result = loaded.get();
            if (result.page() != null) cache.putPage(ticket, result.page());
            return result.response();
        }
        return inSnapshot(() -> {
            target.authorize().run();
            if (cursor.semantic() != null || cursor.hybrid() != null) throw SearchCursor.invalid();
            return keywordPage(target, base, cursor.fallback());
        });
    }

    private <T, R> Optional<KeywordSearchResponse<R>> restore(
        Target<T, R> target,
        Scope scope,
        long seq,
        boolean jobs,
        Page page
    ) {
        target.authorize().run();
        var f = scope.filters();
        if (
            fence.sequence() != seq || !page.mode().equals(f.mode()) || page.refs().size() > f.limit()
        ) return Optional.empty();
        if (
            scope.model() != null &&
            (!embeddings.mockOnly() || embeddings.activeModel().filter(scope.model()::equals).isEmpty())
        ) return Optional.empty();
        List<UUID> ids = page.refs().stream().map(Ref::id).toList();
        Map<UUID, T> live = ids.isEmpty() ? Map.of() : target.loadByIds().apply(ids);
        if (!live.keySet().containsAll(ids)) return Optional.empty();
        List<R> items = target.output().apply(ids.stream().map(live::get).toList());
        if (!page.refs().equals(fence.references(items, jobs))) return Optional.empty();
        return Optional.of(
            switch (scope.mode()) {
                case KEYWORD -> KeywordSearchResponse.from(f, items, page.nextCursor());
                case SEMANTIC -> KeywordSearchResponse.semantic(
                    f,
                    scope.model().space(),
                    items,
                    page.nextCursor()
                );
                case HYBRID -> KeywordSearchResponse.hybrid(
                    f,
                    scope.model().space(),
                    items,
                    page.nextCursor()
                );
            }
        );
    }

    private record Loaded<R>(KeywordSearchResponse<R> response, Page page) {}

    private <R> Loaded<R> capture(KeywordSearchResponse<R> response, Ticket ticket, boolean jobs, long seq) {
        if (ticket == null || response.degraded() || fence.sequence() != seq) return new Loaded<>(
            response,
            null
        );
        var refs = fence.references(response.items(), jobs);
        if (refs.size() != response.items().size()) return new Loaded<>(response, null);
        return new Loaded<>(response, new Page(refs, response.page().nextCursor(), response.retrievalMode()));
    }

    private <T, R> Optional<Loaded<R>> fetch(
        Target<T, R> target,
        Scope scope,
        Continuation cursor,
        long seq,
        Ticket ticket,
        boolean jobs
    ) {
        if (scope.model() == null) {
            if (!"KEYWORD_ONLY".equals(scope.filters().mode())) return Optional.empty();
            return inSnapshot(() -> {
                target.authorize().run();
                return Optional.of(capture(keywordPage(target, scope, cursor.fallback()), ticket, jobs, seq));
            });
        }
        String query = scope.filters().query();
        String vector = query == null
            ? null
            : embeddings.encode(query, scope.model(), scope.subject(), seq, cache).orElse(null);
        if (query != null && vector == null) return Optional.empty();
        boolean hybrid = scope.mode() == SearchCursor.Mode.HYBRID;
        try {
            return inSnapshot(() -> {
                var page = hybrid
                    ? hybridPage(target, scope, cursor, vector)
                    : semanticPage(target, scope, cursor, vector);
                return page.map(result -> capture(result, ticket, jobs, seq));
            });
        } catch (SemanticSqlUnavailable unavailable) {
            return Optional.empty();
        } catch (DataAccessException | TransactionException unavailable) {
            if (hybrid) throw unavailable;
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

    private <T, R> Optional<KeywordSearchResponse<R>> hybridPage(
        Target<T, R> target,
        Scope scope,
        Continuation cursor,
        String vector
    ) {
        target.authorize().run();
        Model model = scope.model();
        if (embeddings.activeModel().filter(model::equals).isEmpty()) return Optional.empty();
        if (cursor.fallback() != null) {
            try {
                target.semanticProbe().probe(scope.filters(), model.space(), model.dimensions(), vector);
            } catch (DataAccessException | TransactionException unavailable) {
                throw new SemanticSqlUnavailable(unavailable);
            }
            target.keywordProbe().accept(scope.filters());
            throw SearchCursor.invalid();
        }
        List<UUID> semanticIds;
        try {
            semanticIds = target
                .semanticIds()
                .fetch(scope.filters(), model.space(), model.dimensions(), vector, scope.poolSize());
        } catch (DataAccessException | TransactionException unavailable) {
            throw new SemanticSqlUnavailable(unavailable);
        }
        List<UUID> keywordIds = target.keywordIds().apply(scope.filters(), scope.poolSize());
        var fused = ReciprocalRankFusion.fuse(keywordIds, semanticIds, scope.poolSize());
        var remaining = ReciprocalRankFusion.after(fused, cursor.hybrid());
        int limit = scope.filters().limit();
        boolean hasMore = remaining.size() > limit;
        var visible = hasMore ? remaining.subList(0, limit) : remaining;
        var visibleIds = visible.stream().map(FusedEntry::id).toList();
        var loaded = visibleIds.isEmpty() ? Map.<UUID, T>of() : target.loadByIds().apply(visibleIds);
        List<T> ordered = new ArrayList<>(visibleIds.size());
        for (UUID id : visibleIds) {
            T row = loaded.get(id);
            if (row != null) ordered.add(row);
        }
        var items = target.output().apply(ordered);
        String next = hasMore ? cursors.encodeHybrid(scope, visible.getLast()) : null;
        return Optional.of(KeywordSearchResponse.hybrid(scope.filters(), model.space(), items, next));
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

    private static final class SemanticSqlUnavailable extends RuntimeException {

        private SemanticSqlUnavailable(Throwable cause) {
            super(cause);
        }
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
    private interface SemanticPoolRead {
        List<UUID> fetch(
            SearchFilters filters,
            String modelSpace,
            int dimensions,
            String vector,
            int poolSize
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
        BiFunction<SearchFilters, Integer, List<UUID>> keywordIds,
        Consumer<SearchFilters> keywordProbe,
        Function<List<UUID>, Map<UUID, T>> loadByIds,
        SemanticRead<T> semantic,
        SemanticPoolRead semanticIds,
        SemanticProbe semanticProbe,
        Function<List<T>, List<R>> output
    ) {}

    private record Preparation<T>(Scope scope, KeywordSearchResponse<T> keywordPage, long seq) {}

    private record Results<T>(List<T> values, String nextCursor) {}
}
