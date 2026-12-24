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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.Hit;
import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.Key;
import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.ProfileRow;
import com.talentgraph.ai.discovery.SemanticQueryEmbedding.Model;
import com.talentgraph.ai.discovery.cache.ScopedDiscoveryCache;
import com.talentgraph.ai.discovery.cache.SearchPageCodec.Page;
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
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class SemanticSearchServiceTest {

    private static final String SPACE = "mock:hash-2:v1:2";
    private static final String ROUTE = "/api/v1/search/jobs";
    private static final UUID ACCOUNT = UUID.fromString("10000000-0000-4000-8000-000000000001");
    private static final UUID FIRST = UUID.fromString("20000000-0000-4000-8000-000000000001");
    private static final UUID SECOND = UUID.fromString("20000000-0000-4000-8000-000000000002");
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
            new MockEnvironment().withProperty("app.cursor.hmac-key", "semantic-test-key")
        )
    );
    private final ScopedDiscoveryCache cache = mock(ScopedDiscoveryCache.class);
    private final DiscoveryCacheSnapshot fence = mock(DiscoveryCacheSnapshot.class);
    private KeywordSearchService search;

    @BeforeEach
    void setup() {
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        var beans = new StaticListableBeanFactory();
        beans.addBean("transactions", manager);
        search = new KeywordSearchService(
            cache,
            fence,
            keyword,
            semantic,
            companies,
            projections,
            sessions,
            new SearchCursor(hmac),
            new SemanticQueryEmbedding(router, provider),
            new SearchProperties(100, 200),
            beans.getBeanProvider(PlatformTransactionManager.class)
        );
        when(router.activeProviderId()).thenReturn("mock");
        when(router.activeEmbeddingModelSpace()).thenReturn(SPACE);
        when(router.activeEmbeddingDimensions()).thenReturn(2);
        when(keyword.hasLiveProfile(ACCOUNT)).thenReturn(true);
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void skewDuringRestoreOrCaptureNeverPublishesUnderTheOldCursor(boolean hit) {
        var ticket = new ScopedDiscoveryCache.Ticket("synthetic", "srch", 60);
        when(cache.enabled()).thenReturn(true);
        when(cache.search(any(), eq(true), eq(7L), any())).thenReturn(ticket);
        when(fence.sequence()).thenReturn(7L, -1L);
        if (hit) when(cache.page(ticket)).thenReturn(
            java.util.Optional.of(new Page(List.of(), null, "SEMANTIC_ONLY"))
        );
        when(provider.embed(any())).thenReturn(success(SPACE, new float[] { 1, 0 }));
        assertSemantic(search.jobs(CANDIDATE, withQuery("Java")));
        verify(cache).page(ticket);
        verify(fence, times(2)).sequence();
        verify(provider).embed(any());
        verify(semantic).jobs(any(), isNull(), eq(SPACE), eq(2), any());
        verify(cache, never()).putPage(any(), any());
        if (hit) verify(cache, never()).vector(any());
    }

    @Test
    void semanticWithoutQueryReadsCompatibleCorpusWithoutAnEmbedding() {
        var output = search.jobs(CANDIDATE, Map.of("mode", value("SEMANTIC_ONLY")));
        assertSemantic(output);
        assertThat(output.items()).isEmpty();
        verify(semantic).jobs(any(), isNull(), eq(SPACE), eq(2), isNull());
        verify(keyword, never()).jobs(any(), any());
        verifyNoInteractions(provider);
    }

    @Test
    void sendsOnlyRedactedTextOutsideTransactionsWithFreshOpaqueKeys() {
        when(provider.embed(any())).thenAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return success(SPACE, new float[] { 1, 0 });
        });
        var params = withQuery("Java demo@example.invalid");
        assertSemantic(search.jobs(CANDIDATE, params));
        assertSemantic(search.jobs(CANDIDATE, params));
        var requests = ArgumentCaptor.forClass(EmbeddingProviderPort.EmbeddingRequest.class);
        verify(provider, times(2)).embed(requests.capture());
        assertThat(requests.getAllValues()).allSatisfy(request -> {
            assertThat(request.redactedCanonicalText()).isEqualTo("Java");
            assertThat(request.requestedModelSpace()).isEqualTo(SPACE);
            assertThat(request.expectedDimensions()).isEqualTo(2);
            assertThat(request.operationKey()).matches("[0-9a-f-]{36}:1").doesNotContain(ACCOUNT.toString());
        });
        assertThat(
            requests.getAllValues().stream().map(EmbeddingProviderPort.EmbeddingRequest::operationKey)
        ).doesNotHaveDuplicates();
    }

    @Test
    void redactedEmptyInputAndNonMockConfigurationFallBackBeforeProvider() {
        assertFallback(search.jobs(CANDIDATE, withQuery("demo@example.invalid")));
        when(router.activeProviderId()).thenReturn("openai");
        assertFallback(search.jobs(CANDIDATE, withQuery("java")));
        verifyNoInteractions(provider, semantic);
    }

    @Test
    void keywordOnlyUsesExistingEnvelopeWithoutEmbedding() {
        var response = search.jobs(CANDIDATE, Map.of("mode", value("KEYWORD_ONLY"), "query", value("java")));
        assertThat(response.retrievalMode()).isEqualTo("KEYWORD_ONLY");
        assertThat(response.degraded()).isFalse();
        assertThat(response.degradedReason()).isNull();
        assertThat(response.scoringVersion()).isEqualTo("keyword-fts-1");
        assertThat(response.modelVersion()).isNull();
        verifyNoInteractions(provider, semantic, router);
    }

    @Test
    void authFiltersAndMalformedCursorsAreRejectedBeforeProvider() {
        when(keyword.hasLiveProfile(ACCOUNT)).thenReturn(false);
        assertError(() -> search.jobs(CANDIDATE, withQuery("java")), ApiErrorCode.INVALID_STATE);
        when(keyword.hasLiveProfile(ACCOUNT)).thenReturn(true);
        doThrow(new ApiException(ApiErrorCode.NOT_FOUND, null))
            .when(companies)
            .requireActiveCompanyMember(FIRST, ACCOUNT);
        assertError(() -> search.profiles(RECRUITER, FIRST, withQuery("java")), ApiErrorCode.NOT_FOUND);
        assertError(
            () ->
                search.profiles(
                    RECRUITER,
                    SECOND,
                    Map.of("employmentType", value("FULL_TIME"), "mode", value("SEMANTIC_ONLY"))
                ),
            ApiErrorCode.INVALID_VALUE
        );
        assertError(
            () -> search.jobs(CANDIDATE, continuation("java", "broken")),
            ApiErrorCode.INVALID_CURSOR
        );
        verifyNoInteractions(provider, semantic);
    }

    @Test
    void postProviderAuthorizationDenialIsReturnedBeforeEitherRetrieval() {
        when(provider.embed(any())).thenReturn(success(SPACE, new float[] { 1, 0 }));
        doNothing()
            .doThrow(new ApiException(ApiErrorCode.UNAUTHENTICATED, null))
            .when(sessions)
            .requireLive(CANDIDATE);
        assertError(() -> search.jobs(CANDIDATE, withQuery("java")), ApiErrorCode.UNAUTHENTICATED);
        verify(provider).embed(any());
        verify(keyword, never()).jobs(any(), any());
        verifyNoInteractions(semantic);
    }

    @Test
    void activeSqlTransactionDisallowsProviderDispatch() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertFallback(search.jobs(CANDIDATE, withQuery("java")));
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
        verifyNoInteractions(provider, semantic);
    }

    @ParameterizedTest
    @MethodSource("unusableResponses")
    void unusableProviderResponsesUseKeyword(EmbeddingResponse response) {
        when(provider.embed(any())).thenReturn(response);
        assertFallback(search.jobs(CANDIDATE, withQuery("java")));
        verifyNoInteractions(semantic);
    }

    static Stream<Arguments> unusableResponses() {
        return Stream.of(
            Arguments.of((EmbeddingResponse) null),
            Arguments.of(EmbeddingResponse.gateDenied("test_reason", SPACE, "mock")),
            Arguments.of(
                EmbeddingResponse.transientFailure("test_reason", SPACE, "mock", BigDecimal.ZERO, false)
            ),
            Arguments.of(
                EmbeddingResponse.permanentFailure("test_reason", SPACE, "mock", BigDecimal.ZERO, false, null)
            ),
            Arguments.of(success(SPACE, new float[] { 0, 0 })),
            Arguments.of(success("mock:other:v1:2", new float[] { 1, 0 }))
        );
    }

    @Test
    void providerAndSemanticSqlFailuresUseKeywordAndDualFailureReturns503() {
        when(provider.embed(any())).thenThrow(new IllegalStateException("private provider detail"));
        assertFallback(search.jobs(CANDIDATE, withQuery("java")));
        doReturn(success(SPACE, new float[] { 1, 0 })).when(provider).embed(any());
        when(semantic.jobs(any(), any(), eq(SPACE), eq(2), any())).thenThrow(
            new DataAccessResourceFailureException("private semantic SQL")
        );
        assertFallback(search.jobs(CANDIDATE, withQuery("java")));
        when(keyword.jobs(any(), any())).thenThrow(
            new DataAccessResourceFailureException("private keyword SQL")
        );
        assertError(() -> search.jobs(CANDIDATE, withQuery("java")), ApiErrorCode.SEARCH_UNAVAILABLE);
    }

    @Test
    void healthySemanticDoesNotReadKeywordResults() {
        when(keyword.jobs(any(), any())).thenThrow(
            new DataAccessResourceFailureException("keyword unavailable")
        );
        when(provider.embed(any())).thenReturn(success(SPACE, new float[] { 1, 0 }));
        assertSemantic(search.jobs(CANDIDATE, withQuery("java")));
        verify(keyword, never()).jobs(any(), any());
    }

    @Test
    void fallbackCursorContinuesDuringOutageAndFailsOnceSemanticRecovers() {
        when(keyword.jobs(any(), isNull())).thenReturn(List.of(hit(FIRST), hit(SECOND)));
        when(provider.embed(any())).thenReturn(null);
        String cursor = search.jobs(CANDIDATE, withQuery("java")).page().nextCursor();
        assertThat(cursor).isNotBlank();
        assertFallback(search.jobs(CANDIDATE, continuation("java", cursor)));
        verify(keyword).jobs(any(), eq(hit(FIRST).key()));
        when(provider.embed(any())).thenReturn(success(SPACE, new float[] { 1, 0 }));
        assertError(() -> search.jobs(CANDIDATE, continuation("java", cursor)), ApiErrorCode.INVALID_CURSOR);
        verify(semantic).probeJobs(any(), eq(SPACE), eq(2), any());
        verify(semantic, never()).jobs(any(), any(), any(), anyInt(), any());
    }

    @Test
    void fallbackCursorRejectionOnSemanticRecoverySkipsFullFetchHydrationAndCursorSigning() {
        var first = profileHit(FIRST);
        var second = profileHit(SECOND);
        when(keyword.profiles(any(), isNull())).thenReturn(List.of(first, second));
        when(keyword.profiles(any(), eq(first.key()))).thenReturn(List.of(second));
        when(provider.embed(any())).thenReturn(null);
        String fallbackCursor = search.profiles(RECRUITER, FIRST, withQuery("java")).page().nextCursor();
        assertThat(fallbackCursor).isNotBlank();
        clearInvocations(semantic, projections, hmac);

        when(provider.embed(any())).thenReturn(success(SPACE, new float[] { 1, 0 }));
        doThrow(new DataAccessResourceFailureException("semantic probe outage"))
            .when(semantic)
            .probeProfiles(any(), eq(SPACE), eq(2), any());
        assertFallback(search.profiles(RECRUITER, FIRST, continuation("java", fallbackCursor)));
        verify(keyword).profiles(any(), eq(first.key()));

        clearInvocations(semantic, projections, hmac);
        doNothing().when(semantic).probeProfiles(any(), eq(SPACE), eq(2), any());
        assertError(
            () -> search.profiles(RECRUITER, FIRST, continuation("java", fallbackCursor)),
            ApiErrorCode.INVALID_CURSOR
        );
        verify(semantic).probeProfiles(any(), eq(SPACE), eq(2), any());
        verify(semantic, never()).profiles(any(), any(), any(), anyInt(), any());
        verifyNoInteractions(projections);
        verify(hmac, never()).encode(any(), any(), any(), any(), any(), any());
    }

    @Test
    void querylessSemanticCursorRejectsFallbackAndModelChanges() {
        var first = unrankedHit(FIRST);
        var second = unrankedHit(SECOND);
        when(semantic.jobs(any(), isNull(), eq(SPACE), eq(2), isNull())).thenReturn(List.of(first, second));
        var queryless = Map.of("mode", value("SEMANTIC_ONLY"), "limit", value("1"));
        String semanticCursor = search.jobs(CANDIDATE, queryless).page().nextCursor();
        assertThat(semanticCursor).isNotBlank();

        var withSemanticCursor = Map.of(
            "mode",
            value("SEMANTIC_ONLY"),
            "limit",
            value("1"),
            "cursor",
            value(semanticCursor)
        );
        when(semantic.jobs(any(), eq(first.key()), eq(SPACE), eq(2), isNull())).thenThrow(
            new DataAccessResourceFailureException("semantic sql outage")
        );
        assertError(() -> search.jobs(CANDIDATE, withSemanticCursor), ApiErrorCode.INVALID_CURSOR);

        when(router.activeEmbeddingModelSpace()).thenReturn("mock:different:v1:2");
        clearInvocations(semantic);
        assertError(() -> search.jobs(CANDIDATE, withSemanticCursor), ApiErrorCode.INVALID_CURSOR);
        verifyNoInteractions(semantic);

        when(router.activeEmbeddingModelSpace()).thenReturn(SPACE);
        when(semantic.jobs(any(), isNull(), eq(SPACE), eq(2), isNull())).thenThrow(
            new DataAccessResourceFailureException("semantic sql outage")
        );
        when(keyword.jobs(any(), isNull())).thenReturn(List.of(first, second));
        String fallbackCursor = search.jobs(CANDIDATE, queryless).page().nextCursor();
        assertThat(fallbackCursor).isNotBlank();

        var withFallbackCursor = Map.of(
            "mode",
            value("SEMANTIC_ONLY"),
            "limit",
            value("1"),
            "cursor",
            value(fallbackCursor)
        );
        clearInvocations(semantic);
        doNothing().when(semantic).probeJobs(any(), eq(SPACE), eq(2), isNull());
        assertError(() -> search.jobs(CANDIDATE, withFallbackCursor), ApiErrorCode.INVALID_CURSOR);
        verify(semantic).probeJobs(any(), eq(SPACE), eq(2), isNull());
        verify(semantic, never()).jobs(any(), any(), any(), anyInt(), any());
        verifyNoInteractions(provider);
    }

    @Test
    void semanticCursorRejectsFallbackAndModelChanges() {
        when(provider.embed(any())).thenReturn(success(SPACE, new float[] { 1, 0 }));
        when(semantic.jobs(any(), isNull(), eq(SPACE), eq(2), any())).thenReturn(
            List.of(hit(FIRST), hit(SECOND))
        );
        String cursor = search.jobs(CANDIDATE, withQuery("java")).page().nextCursor();
        assertThat(cursor).isNotBlank();
        when(provider.embed(any())).thenReturn(null);
        assertError(() -> search.jobs(CANDIDATE, continuation("java", cursor)), ApiErrorCode.INVALID_CURSOR);
        when(router.activeEmbeddingModelSpace()).thenReturn("mock:different:v1:2");
        assertError(() -> search.jobs(CANDIDATE, continuation("java", cursor)), ApiErrorCode.INVALID_CURSOR);
        verify(provider, times(2)).embed(any());
    }

    @ParameterizedTest
    @ValueSource(strings = { "-0.000001", "2.000001", "NaN", "1.00000" })
    void rejectsSignedButMalformedDistanceBeforeProvider(String distance) {
        var scope = SearchCursor.Scope.semantic(
            "CANDIDATE:" + ACCOUNT,
            ROUTE,
            SearchFilters.parse(withQuery("java"), true),
            new Model(SPACE, 2)
        );
        String cursor = hmac.encode(
            scope.subject(),
            ROUTE,
            scope.hash(),
            scope.sort(),
            scope.version(),
            distance + "|" + FIRST
        );
        assertError(() -> search.jobs(CANDIDATE, continuation("java", cursor)), ApiErrorCode.INVALID_CURSOR);
        verifyNoInteractions(provider, semantic);
    }

    private static void assertSemantic(KeywordSearchResponse<?> output) {
        assertThat(output.retrievalMode()).isEqualTo("SEMANTIC_ONLY");
        assertThat(output.degraded()).isFalse();
        assertThat(output.degradedReason()).isNull();
        assertThat(output.scoringVersion()).isEqualTo("semantic-cosine-1");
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
        return Map.of("mode", value("SEMANTIC_ONLY"), "query", value(query), "limit", value("1"));
    }

    private static Map<String, String[]> continuation(String query, String cursor) {
        return Map.of(
            "mode",
            value("SEMANTIC_ONLY"),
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

    private static Hit<JobPublic> hit(UUID id) {
        var job = new JobPublic(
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
        return new Hit<>(new Key(id, new BigDecimal("1.000000")), job);
    }

    private static Hit<JobPublic> unrankedHit(UUID id) {
        return new Hit<>(new Key(id, null), hit(id).value());
    }

    private static Hit<ProfileRow> profileHit(UUID id) {
        return new Hit<>(
            new Key(id, new BigDecimal("1.000000")),
            new ProfileRow(id, "Java Engineer", "Remote", "MID")
        );
    }
}
