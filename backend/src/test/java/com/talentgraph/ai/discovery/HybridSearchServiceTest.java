package com.talentgraph.ai.discovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.Hit;
import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.Key;
import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.ProfileRow;
import com.talentgraph.ai.discovery.SemanticQueryEmbedding.Model;
import com.talentgraph.ai.identity.ActorRole;
import com.talentgraph.ai.identity.ActorView;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.identity.LiveSessionReader;
import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.KeysetCursor;
import com.talentgraph.ai.shared.ports.AiModelRouterPort;
import com.talentgraph.ai.shared.ports.CompanyScopeAuthorizer;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort.EmbeddingResponse;
import com.talentgraph.ai.shared.ports.ProfileProjectionReader;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class HybridSearchServiceTest {

    private static final String SPACE = "mock:hash-2:v1:2";
    private static final String ROUTE = "/api/v1/search/jobs";
    private static final UUID ACCOUNT = UUID.fromString("10000000-0000-4000-8000-000000000001");
    private static final UUID FIRST = UUID.fromString("20000000-0000-4000-8000-000000000001");
    private static final UUID SECOND = UUID.fromString("20000000-0000-4000-8000-000000000002");
    private static final UUID THIRD = UUID.fromString("20000000-0000-4000-8000-000000000003");
    private static final AuthenticatedPrincipal CANDIDATE = new AuthenticatedPrincipal(
        new ActorView(ACCOUNT, ActorRole.CANDIDATE),
        UUID.randomUUID(),
        0
    );
    private static final AuthenticatedPrincipal RECRUITER = new AuthenticatedPrincipal(
        new ActorView(ACCOUNT, ActorRole.RECRUITER),
        UUID.randomUUID(),
        0
    );

    private final JdbcKeywordSearchRepository keyword = mock(JdbcKeywordSearchRepository.class);
    private final JdbcSemanticSearchRepository semantic = mock(JdbcSemanticSearchRepository.class);
    private final CompanyScopeAuthorizer companies = mock(CompanyScopeAuthorizer.class);
    private final ProfileProjectionReader projections = mock(ProfileProjectionReader.class);
    private final LiveSessionReader sessions = mock(LiveSessionReader.class);
    private final AiModelRouterPort router = mock(AiModelRouterPort.class);
    private final EmbeddingProviderPort provider = mock(EmbeddingProviderPort.class);
    private final KeysetCursor hmac = spy(
        new KeysetCursor(
            new ObjectMapper(),
            new MockEnvironment().withProperty("app.cursor.hmac-key", "hybrid-test-key")
        )
    );
    private PlatformTransactionManager transactions;
    private KeywordSearchService search;

    @BeforeEach
    void setup() {
        transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        search = service(100);
        when(router.activeProviderId()).thenReturn("mock");
        when(router.activeEmbeddingModelSpace()).thenReturn(SPACE);
        when(router.activeEmbeddingDimensions()).thenReturn(2);
        when(keyword.hasLiveProfile(ACCOUNT)).thenReturn(true);
    }

    private KeywordSearchService service(int poolSize) {
        var beans = new StaticListableBeanFactory();
        beans.addBean("transactions", transactions);
        return new KeywordSearchService(
            org.mockito.Mockito.mock(com.talentgraph.ai.discovery.cache.ScopedDiscoveryCache.class),
            org.mockito.Mockito.mock(DiscoveryCacheSnapshot.class),
            keyword,
            semantic,
            companies,
            projections,
            sessions,
            new SearchCursor(hmac),
            new SemanticQueryEmbedding(router, provider),
            new SearchProperties(poolSize, 200),
            beans.getBeanProvider(PlatformTransactionManager.class)
        );
    }

    @Test
    void healthyHybridFusesKeywordAndSemanticPoolsOutsideSqlTransactionAndHydratesPageOnly() {
        when(provider.embed(any())).thenAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return success(SPACE, new float[] { 1, 0 });
        });
        when(keyword.jobIds(any(), eq(100))).thenReturn(List.of(FIRST, SECOND));
        when(semantic.jobIds(any(), eq(SPACE), eq(2), any(), eq(100))).thenReturn(List.of(THIRD, SECOND));
        when(keyword.jobsByIds(List.of(SECOND))).thenReturn(Map.of(SECOND, job(SECOND)));

        var page1 = search.jobs(CANDIDATE, withQuery("java"));
        assertHybrid(page1);
        assertThat(page1.items()).extracting(JobPublic::jobId).containsExactly(SECOND);
        assertThat(page1.page().hasMore()).isTrue();
        assertThat(page1.page().nextCursor()).isNotBlank();
        verify(keyword).jobsByIds(List.of(SECOND));

        when(keyword.jobsByIds(List.of(FIRST))).thenReturn(Map.of(FIRST, job(FIRST)));
        var page2 = search.jobs(CANDIDATE, continuation("java", page1.page().nextCursor()));
        assertHybrid(page2);
        assertThat(page2.items()).extracting(JobPublic::jobId).containsExactly(FIRST);
        assertThat(page2.page().hasMore()).isTrue();

        when(keyword.jobsByIds(List.of(THIRD))).thenReturn(Map.of(THIRD, job(THIRD)));
        var page3 = search.jobs(CANDIDATE, continuation("java", page2.page().nextCursor()));
        assertHybrid(page3);
        assertThat(page3.items()).extracting(JobPublic::jobId).containsExactly(THIRD);
        assertThat(page3.page().hasMore()).isFalse();
        assertThat(page3.page().nextCursor()).isNull();
    }

    @Test
    void querylessHybridFusesPoolsWithoutCallingEmbeddingProvider() {
        when(keyword.jobIds(any(), eq(100))).thenReturn(List.of(FIRST, SECOND));
        when(semantic.jobIds(any(), eq(SPACE), eq(2), isNull(), eq(100))).thenReturn(List.of(SECOND));
        when(keyword.jobsByIds(List.of(SECOND))).thenReturn(Map.of(SECOND, job(SECOND)));
        var params = Map.of("mode", value("HYBRID"), "limit", value("1"));

        var page1 = search.jobs(CANDIDATE, params);
        assertHybrid(page1);
        assertThat(page1.items()).extracting(JobPublic::jobId).containsExactly(SECOND);
        assertThat(page1.page().hasMore()).isTrue();

        when(keyword.jobsByIds(List.of(FIRST))).thenReturn(Map.of(FIRST, job(FIRST)));
        var page2 = search.jobs(
            CANDIDATE,
            Map.of("mode", value("HYBRID"), "limit", value("1"), "cursor", value(page1.page().nextCursor()))
        );
        assertHybrid(page2);
        assertThat(page2.items()).extracting(JobPublic::jobId).containsExactly(FIRST);
        assertThat(page2.page().hasMore()).isFalse();
        verifyNoInteractions(provider);
    }

    @Test
    void emptyHybridCorpusReturnsHealthyHybridWithoutHydrationQueries() {
        when(provider.embed(any())).thenReturn(success(SPACE, new float[] { 1, 0 }));
        when(keyword.jobIds(any(), eq(100))).thenReturn(List.of());
        when(semantic.jobIds(any(), eq(SPACE), eq(2), any(), eq(100))).thenReturn(List.of());

        var response = search.jobs(CANDIDATE, withQuery("java"));
        assertHybrid(response);
        assertThat(response.items()).isEmpty();
        assertThat(response.page().hasMore()).isFalse();
        assertThat(response.page().nextCursor()).isNull();
        verify(keyword, never()).jobsByIds(any());
    }

    @Test
    void semanticSqlOutageRollsBackSnapshotAndDegradesToKeywordFallback() {
        when(provider.embed(any())).thenReturn(success(SPACE, new float[] { 1, 0 }));
        when(semantic.jobIds(any(), eq(SPACE), eq(2), any(), eq(100))).thenThrow(
            new DataAccessResourceFailureException("private semantic SQL failure")
        );
        when(keyword.jobs(any(), isNull())).thenReturn(List.of(jobHit(FIRST)));

        var response = search.jobs(CANDIDATE, withQuery("java"));
        assertFallback(response);
        assertThat(response.items()).extracting(JobPublic::jobId).containsExactly(FIRST);
        verify(transactions).rollback(any());
    }

    @Test
    void keywordOutageDuringHybridReturns503AndNeverDowngradesToSemanticOnly() {
        when(provider.embed(any())).thenReturn(success(SPACE, new float[] { 1, 0 }));
        when(semantic.jobIds(any(), eq(SPACE), eq(2), any(), eq(100))).thenReturn(List.of(FIRST));
        when(keyword.jobIds(any(), eq(100))).thenThrow(
            new DataAccessResourceFailureException("private keyword SQL failure")
        );

        assertError(() -> search.jobs(CANDIDATE, withQuery("java")), ApiErrorCode.SEARCH_UNAVAILABLE);
        verify(keyword, never()).jobs(any(), any());
    }

    @Test
    void fallbackCursorContinuesDuringSemanticOutageAndRejectsCleanlyOnHybridRecovery() {
        var first = profileHit(FIRST);
        var second = profileHit(SECOND);
        when(keyword.profiles(any(), isNull())).thenReturn(List.of(first, second));
        when(keyword.profiles(any(), eq(first.key()))).thenReturn(List.of(second));
        when(provider.embed(any())).thenReturn(null);

        String fallbackCursor = search.profiles(RECRUITER, FIRST, withQuery("java")).page().nextCursor();
        assertThat(fallbackCursor).isNotBlank();
        clearInvocations(semantic, keyword, projections, hmac);

        when(provider.embed(any())).thenReturn(success(SPACE, new float[] { 1, 0 }));
        doThrow(new DataAccessResourceFailureException("semantic down"))
            .when(semantic)
            .probeProfiles(any(), eq(SPACE), eq(2), any());
        assertFallback(search.profiles(RECRUITER, FIRST, continuation("java", fallbackCursor)));
        verify(keyword).profiles(any(), eq(first.key()));

        clearInvocations(semantic, keyword, projections, hmac);
        doNothing().when(semantic).probeProfiles(any(), eq(SPACE), eq(2), any());
        doThrow(new DataAccessResourceFailureException("keyword down")).when(keyword).probeProfiles(any());
        assertError(
            () -> search.profiles(RECRUITER, FIRST, continuation("java", fallbackCursor)),
            ApiErrorCode.SEARCH_UNAVAILABLE
        );

        clearInvocations(semantic, keyword, projections, hmac);
        doNothing().when(keyword).probeProfiles(any());
        assertError(
            () -> search.profiles(RECRUITER, FIRST, continuation("java", fallbackCursor)),
            ApiErrorCode.INVALID_CURSOR
        );
        verify(semantic).probeProfiles(any(), eq(SPACE), eq(2), any());
        verify(keyword).probeProfiles(any());
        verify(semantic, never()).profileIds(any(), any(), anyInt(), any(), anyInt());
        verify(keyword, never()).profileIds(any(), anyInt());
        verify(keyword, never()).profilesByIds(any());
        verifyNoInteractions(projections);
        verify(hmac, never()).encode(any(), any(), any(), any(), any(), any());
    }

    @Test
    void hybridCursorRejectsFallbackModelSpaceAndPoolSizeChanges() {
        when(provider.embed(any())).thenReturn(success(SPACE, new float[] { 1, 0 }));
        when(keyword.jobIds(any(), eq(100))).thenReturn(List.of(FIRST, SECOND));
        when(semantic.jobIds(any(), eq(SPACE), eq(2), any(), eq(100))).thenReturn(List.of(FIRST, SECOND));
        when(keyword.jobsByIds(List.of(FIRST))).thenReturn(Map.of(FIRST, job(FIRST)));

        String cursor = search.jobs(CANDIDATE, withQuery("java")).page().nextCursor();
        assertThat(cursor).isNotBlank();

        // Semantic outage cannot continue a hybrid cursor via keyword fallback.
        when(provider.embed(any())).thenReturn(null);
        assertError(() -> search.jobs(CANDIDATE, continuation("java", cursor)), ApiErrorCode.INVALID_CURSOR);

        // Model space change rejects before calling provider.
        clearInvocations(provider, semantic);
        when(router.activeEmbeddingModelSpace()).thenReturn("mock:different:v1:2");
        assertError(() -> search.jobs(CANDIDATE, continuation("java", cursor)), ApiErrorCode.INVALID_CURSOR);
        verifyNoInteractions(provider, semantic);

        // Pool size change rejects before calling provider.
        when(router.activeEmbeddingModelSpace()).thenReturn(SPACE);
        var differentPool = service(50);
        assertError(
            () -> differentPool.jobs(CANDIDATE, continuation("java", cursor)),
            ApiErrorCode.INVALID_CURSOR
        );
        verifyNoInteractions(provider, semantic);
    }

    @Test
    void postProviderAuthorizationDenialPropagatesWithoutCallingRetrieval() {
        when(provider.embed(any())).thenReturn(success(SPACE, new float[] { 1, 0 }));
        doNothing()
            .doThrow(new ApiException(ApiErrorCode.UNAUTHENTICATED, null))
            .when(sessions)
            .requireLive(CANDIDATE);

        assertError(() -> search.jobs(CANDIDATE, withQuery("java")), ApiErrorCode.UNAUTHENTICATED);
        verify(provider).embed(any());
        verify(keyword, never()).jobIds(any(), anyInt());
        verify(keyword, never()).jobs(any(), any());
        verifyNoInteractions(semantic);
    }

    @ParameterizedTest
    @ValueSource(strings = { "0/61", "2/62", "3/61", "1/30", "bad" })
    void rejectsSignedButMalformedHybridRationalCursorBeforeProvider(String rawScore) {
        var scope = SearchCursor.Scope.hybrid(
            "CANDIDATE:" + ACCOUNT,
            ROUTE,
            SearchFilters.parse(withQuery("java"), true),
            new Model(SPACE, 2),
            100
        );
        String forged = hmac.encode(
            scope.subject(),
            ROUTE,
            scope.hash(),
            scope.sort(),
            scope.version(),
            rawScore + "|" + FIRST
        );
        assertError(() -> search.jobs(CANDIDATE, continuation("java", forged)), ApiErrorCode.INVALID_CURSOR);
        verifyNoInteractions(provider, semantic);
    }

    private static void assertHybrid(KeywordSearchResponse<?> output) {
        assertThat(output.retrievalMode()).isEqualTo("HYBRID");
        assertThat(output.degraded()).isFalse();
        assertThat(output.degradedReason()).isNull();
        assertThat(output.scoringVersion()).isEqualTo("hybrid-rrf-1");
        assertThat(output.modelVersion()).isEqualTo(SPACE);
    }

    private static void assertFallback(KeywordSearchResponse<?> output) {
        assertThat(output.retrievalMode()).isEqualTo("KEYWORD_FALLBACK");
        assertThat(output.degraded()).isTrue();
        assertThat(output.degradedReason()).isEqualTo("SEMANTIC_UNAVAILABLE");
        assertThat(output.scoringVersion()).isEqualTo("keyword-fts-1");
        assertThat(output.modelVersion()).isNull();
    }

    private static void assertError(Runnable work, ApiErrorCode code) {
        assertThatThrownBy(work::run).isInstanceOfSatisfying(ApiException.class, error ->
            assertThat(error.code()).isEqualTo(code)
        );
    }

    private static String[] value(String value) {
        return new String[] { value };
    }

    private static Map<String, String[]> withQuery(String query) {
        return Map.of("mode", value("HYBRID"), "query", value(query), "limit", value("1"));
    }

    private static Map<String, String[]> continuation(String query, String cursor) {
        return Map.of(
            "mode",
            value("HYBRID"),
            "query",
            value(query),
            "limit",
            value("1"),
            "cursor",
            value(cursor)
        );
    }

    private static EmbeddingResponse success(String model, float[] vector) {
        return EmbeddingResponse.success(
            vector,
            model,
            "mock",
            1,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            false,
            null
        );
    }

    private static JobPublic job(UUID id) {
        return new JobPublic(
            id,
            ACCOUNT,
            "Java engineer",
            "Fixture",
            "Java",
            List.of(),
            null,
            "FULL_TIME",
            "MID",
            Instant.EPOCH,
            1
        );
    }

    private static Hit<JobPublic> jobHit(UUID id) {
        return new Hit<>(new Key(id, new BigDecimal("1.000000")), job(id));
    }

    private static Hit<ProfileRow> profileHit(UUID id) {
        return new Hit<>(
            new Key(id, new BigDecimal("1.000000")),
            new ProfileRow(id, "Java Engineer", "Remote", "MID")
        );
    }
}
