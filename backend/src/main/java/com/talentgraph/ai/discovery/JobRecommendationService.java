package com.talentgraph.ai.discovery;

import com.talentgraph.ai.discovery.MatchingModels.ComponentStatus;
import com.talentgraph.ai.discovery.MatchingModels.Recommendation;
import com.talentgraph.ai.discovery.RecommendationCursor.Key;
import com.talentgraph.ai.discovery.RecommendationCursor.PageArgs;
import com.talentgraph.ai.discovery.RecommendationCursor.Scope;
import com.talentgraph.ai.discovery.SemanticQueryEmbedding.Model;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.identity.LiveSessionReader;
import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.PageResponse;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class JobRecommendationService {

    private static final String ROUTE = "/api/v1/recommendations/jobs";

    private final JdbcMatchingRepository repository;
    private final LiveSessionReader sessions;
    private final SemanticQueryEmbedding embeddings;
    private final RecommendationCursor cursors;
    private final SearchProperties searchProperties;
    private final ObjectProvider<PlatformTransactionManager> transactions;

    JobRecommendationService(
        JdbcMatchingRepository repository,
        LiveSessionReader sessions,
        SemanticQueryEmbedding embeddings,
        RecommendationCursor cursors,
        SearchProperties searchProperties,
        ObjectProvider<PlatformTransactionManager> transactions
    ) {
        this.repository = repository;
        this.sessions = sessions;
        this.embeddings = embeddings;
        this.cursors = cursors;
        this.searchProperties = searchProperties;
        this.transactions = transactions;
    }

    PageResponse<Recommendation> recommendJobs(
        AuthenticatedPrincipal principal,
        Map<String, String[]> parameters
    ) {
        try {
            return inSnapshot(() -> computePage(principal, parameters));
        } catch (DataAccessException | TransactionException unavailable) {
            throw ApiException.keywordSearchUnavailable();
        }
    }

    private PageResponse<Recommendation> computePage(
        AuthenticatedPrincipal principal,
        Map<String, String[]> parameters
    ) {
        sessions.requireLive(principal);
        var candidate = repository
            .findLiveCandidateEvidence(principal.accountId())
            .orElseThrow(() -> new ApiException(ApiErrorCode.INVALID_STATE, null));
        PageArgs args = PageArgs.parse(parameters);
        Model activeModel = embeddings.activeModel().orElse(null);
        String activeModelSpace = activeModel == null ? null : activeModel.space();
        Integer activeModelDimensions = activeModel == null ? null : activeModel.dimensions();
        int poolSize = searchProperties.recommendationPoolSize();
        var scope = new Scope(
            "CANDIDATE:" + principal.accountId(),
            ROUTE,
            candidate.profileId(),
            candidate.revision(),
            activeModelSpace,
            activeModelDimensions,
            poolSize
        );
        Key after = cursors.decode(scope, args.cursor());

        var candidates = repository.loadEligibleJobCandidates(candidate, activeModel, poolSize);
        if (candidates.isEmpty()) {
            return new PageResponse<>(List.of(), new PageResponse.PageMeta(args.limit(), false, null));
        }
        List<RankedRecommendation> ranked = new ArrayList<>(candidates.size());
        for (var jobCandidate : candidates) {
            var evaluation = MatchingEngine.evaluate(candidate, jobCandidate, activeModelSpace);
            boolean available =
                evaluation.fit().status() == ComponentStatus.AVAILABLE && evaluation.fit().score() != null;
            var key = new Key(
                available,
                available ? evaluation.fit().score() : null,
                available ? evaluation.availableWeight() : 0,
                jobCandidate.job().jobId()
            );
            var rec = new Recommendation(
                jobCandidate.job(),
                evaluation.fit(),
                MatchingModels.SCORING_VERSION
            );
            ranked.add(new RankedRecommendation(key, rec));
        }
        ranked.sort(Comparator.comparing(RankedRecommendation::key));

        List<RankedRecommendation> filtered = after == null
            ? ranked
            : ranked
                .stream()
                .filter(item -> item.key().compareTo(after) > 0)
                .toList();
        boolean hasMore = filtered.size() > args.limit();
        List<RankedRecommendation> visible = hasMore ? filtered.subList(0, args.limit()) : filtered;
        String nextCursor = hasMore ? cursors.encode(scope, visible.getLast().key()) : null;
        return new PageResponse<>(
            visible.stream().map(RankedRecommendation::recommendation).toList(),
            new PageResponse.PageMeta(args.limit(), hasMore, nextCursor)
        );
    }

    private <T> T inSnapshot(Supplier<T> work) {
        PlatformTransactionManager manager = transactions.getIfAvailable();
        if (manager == null) throw ApiException.keywordSearchUnavailable();
        var snapshot = new TransactionTemplate(manager);
        snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        snapshot.setReadOnly(true);
        return snapshot.execute(status -> work.get());
    }

    private record RankedRecommendation(Key key, Recommendation recommendation) {}
}
