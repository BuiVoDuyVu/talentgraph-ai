package com.talentgraph.ai.discovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.discovery.MatchingEngine.CandidateEvidence;
import com.talentgraph.ai.discovery.MatchingEngine.CandidateSkillFact;
import com.talentgraph.ai.discovery.MatchingEngine.JobCandidate;
import com.talentgraph.ai.discovery.MatchingEngine.SkillKey;
import com.talentgraph.ai.discovery.MatchingModels.ComponentStatus;
import com.talentgraph.ai.identity.ActorRole;
import com.talentgraph.ai.identity.ActorView;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.identity.LiveSessionReader;
import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.KeysetCursor;
import com.talentgraph.ai.shared.ports.AiModelRouterPort;
import com.talentgraph.ai.shared.ports.EmbeddingProviderPort;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

class JobRecommendationServiceTest {

    private static final String SPACE = "mock:hash-1536:v1:1536";
    private static final String ROUTE = "/api/v1/recommendations/jobs";
    private static final UUID ACCOUNT = UUID.fromString("10000000-0000-4000-8000-000000000001");
    private static final UUID PROFILE = UUID.fromString("11000000-0000-4000-8000-000000000001");
    private static final UUID COMPANY = UUID.fromString("20000000-0000-4000-8000-000000000001");
    private static final UUID SKILL = UUID.fromString("00000000-0000-4000-8000-000000000004");
    private static final UUID JOB_LOW_HEX = UUID.fromString("03400000-0000-4000-8000-000000000001");
    private static final UUID JOB_HIGH_HEX = UUID.fromString("93400000-0000-4000-8000-000000000002");
    private static final UUID JOB_BEST = UUID.fromString("34000000-0000-4000-8000-000000000003");
    private static final UUID JOB_UNKNOWN = UUID.fromString("34000000-0000-4000-8000-000000000004");
    private static final AuthenticatedPrincipal CANDIDATE = new AuthenticatedPrincipal(
        new ActorView(ACCOUNT, ActorRole.CANDIDATE),
        UUID.randomUUID(),
        0
    );

    private final JdbcMatchingRepository repository = mock(JdbcMatchingRepository.class);
    private final LiveSessionReader sessions = mock(LiveSessionReader.class);
    private final AiModelRouterPort router = mock(AiModelRouterPort.class);
    private final EmbeddingProviderPort provider = mock(EmbeddingProviderPort.class);
    private final KeysetCursor hmac = new KeysetCursor(
        new ObjectMapper(),
        new MockEnvironment().withProperty("app.cursor.hmac-key", "match-test-key")
    );
    private PlatformTransactionManager transactions;
    private JobRecommendationService service;

    @BeforeEach
    void setup() {
        transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        service = createService(200);
        when(router.activeEmbeddingModelSpace()).thenReturn(SPACE);
        when(router.activeEmbeddingDimensions()).thenReturn(1536);
    }

    private JobRecommendationService createService(int recommendationPoolSize) {
        var beans = new StaticListableBeanFactory();
        beans.addBean("transactions", transactions);
        return new JobRecommendationService(
            repository,
            sessions,
            new SemanticQueryEmbedding(router, provider),
            new RecommendationCursor(hmac),
            new SearchProperties(100, recommendationPoolSize),
            beans.getBeanProvider(PlatformTransactionManager.class)
        );
    }

    @Test
    void enforcesA1OrderingAndRejectsUnknownOrDuplicatePageArgs() {
        doThrow(new ApiException(ApiErrorCode.UNAUTHENTICATED, null)).when(sessions).requireLive(CANDIDATE);
        assertError(
            () -> service.recommendJobs(CANDIDATE, Map.of("unknown", new String[] { "x" })),
            ApiErrorCode.UNAUTHENTICATED
        );
        verifyNoInteractions(repository);

        org.mockito.Mockito.reset(sessions);
        when(repository.findLiveCandidateEvidence(ACCOUNT)).thenReturn(Optional.empty());
        assertError(
            () -> service.recommendJobs(CANDIDATE, Map.of("unknown", new String[] { "x" })),
            ApiErrorCode.INVALID_STATE
        );

        when(repository.findLiveCandidateEvidence(ACCOUNT)).thenReturn(
            Optional.of(candidate(1L, null, null))
        );
        assertError(
            () -> service.recommendJobs(CANDIDATE, Map.of("mode", new String[] { "HYBRID" })),
            ApiErrorCode.INVALID_VALUE
        );
        assertError(
            () -> service.recommendJobs(CANDIDATE, Map.of("limit", new String[] { "1", "2" })),
            ApiErrorCode.INVALID_VALUE
        );
        assertError(
            () -> service.recommendJobs(CANDIDATE, Map.of("limit", new String[] { "0" })),
            ApiErrorCode.INVALID_VALUE
        );
        assertError(
            () -> service.recommendJobs(CANDIDATE, Map.of("cursor", new String[] { "   " })),
            ApiErrorCode.INVALID_CURSOR
        );
        verifyNoInteractions(provider);
    }

    @Test
    void ordersByAvailableTierFitScoreWeightUnsignedUuidAndPaginatesWithoutProviderCalls() {
        var evidence = candidate(2L, null, null);
        when(repository.findLiveCandidateEvidence(ACCOUNT)).thenReturn(Optional.of(evidence));
        // JOB_BEST: skill=1.0 (45) + semantic=1.0 (30) -> score 1.0, weight 75 -> #1
        // JOB_LOW_HEX: skill=1.0 (45), no vector -> score 1.0, weight 45, id 0340... -> #2
        // JOB_HIGH_HEX: skill=1.0 (45), no vector -> score 1.0, weight 45, id 9340... -> #3
        // JOB_UNKNOWN: no requirements, no vector -> UNKNOWN -> #4
        when(repository.loadEligibleJobCandidates(eq(evidence), any(), eq(200))).thenReturn(
            List.of(
                new JobCandidate(job(JOB_UNKNOWN, List.of()), null),
                new JobCandidate(job(JOB_HIGH_HEX, List.of(req())), null),
                new JobCandidate(job(JOB_LOW_HEX, List.of(req())), null),
                new JobCandidate(job(JOB_BEST, List.of(req())), BigDecimal.ZERO)
            )
        );

        var page1 = service.recommendJobs(CANDIDATE, Map.of("limit", new String[] { "2" }));
        assertThat(page1.items())
            .extracting(r -> r.job().jobId())
            .containsExactly(JOB_BEST, JOB_LOW_HEX);
        assertThat(page1.items()).allSatisfy(r -> {
            assertThat(r.scoringVersion()).isEqualTo("match-v1");
            assertThat(r.fit().status()).isEqualTo(ComponentStatus.AVAILABLE);
        });
        assertThat(page1.page().hasMore()).isTrue();

        var page2 = service.recommendJobs(
            CANDIDATE,
            Map.of("limit", new String[] { "2" }, "cursor", new String[] { page1.page().nextCursor() })
        );
        assertThat(page2.items())
            .extracting(r -> r.job().jobId())
            .containsExactly(JOB_HIGH_HEX, JOB_UNKNOWN);
        assertThat(page2.items().get(1).fit().status()).isEqualTo(ComponentStatus.UNKNOWN);
        assertThat(page2.items().get(1).fit().score()).isNull();
        assertThat(page2.page().hasMore()).isFalse();
        assertThat(page2.page().nextCursor()).isNull();

        // Revision change invalidates prior cursor cleanly.
        when(repository.findLiveCandidateEvidence(ACCOUNT)).thenReturn(
            Optional.of(candidate(3L, null, null))
        );
        assertError(
            () ->
                service.recommendJobs(
                    CANDIDATE,
                    Map.of(
                        "limit",
                        new String[] { "2" },
                        "cursor",
                        new String[] { page1.page().nextCursor() }
                    )
                ),
            ApiErrorCode.INVALID_CURSOR
        );
        verifyNoInteractions(provider);
    }

    @Test
    void returnsEmptyPageOnEmptyCorpusAnd503OnDatabaseFailure() {
        var evidence = candidate(1L, null, null);
        when(repository.findLiveCandidateEvidence(ACCOUNT)).thenReturn(Optional.of(evidence));
        when(repository.loadEligibleJobCandidates(eq(evidence), any(), eq(200))).thenReturn(List.of());

        var empty = service.recommendJobs(CANDIDATE, Map.of());
        assertThat(empty.items()).isEmpty();
        assertThat(empty.page().hasMore()).isFalse();
        assertThat(empty.page().nextCursor()).isNull();

        when(repository.loadEligibleJobCandidates(eq(evidence), any(), eq(200))).thenThrow(
            new DataAccessResourceFailureException("private SQL detail")
        );
        assertError(() -> service.recommendJobs(CANDIDATE, Map.of()), ApiErrorCode.SEARCH_UNAVAILABLE);
        verify(transactions).rollback(any());
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            "2|0.500000|45|" + "34000000-0000-4000-8000-000000000003",
            "1|1.000001|45|" + "34000000-0000-4000-8000-000000000003",
            "1|0.500000|0|" + "34000000-0000-4000-8000-000000000003",
            "1|0.500000|101|" + "34000000-0000-4000-8000-000000000003",
            "0|0.500000|0|" + "34000000-0000-4000-8000-000000000003",
            "0|NONE|45|" + "34000000-0000-4000-8000-000000000003",
        }
    )
    void rejectsSignedMalformedRecommendationCursors(String payload) {
        var evidence = candidate(1L, null, null);
        when(repository.findLiveCandidateEvidence(ACCOUNT)).thenReturn(Optional.of(evidence));
        var scope = new RecommendationCursor.Scope(
            "CANDIDATE:" + ACCOUNT,
            ROUTE,
            PROFILE,
            1L,
            SPACE,
            1536,
            200
        );
        String forged = hmac.encode(
            scope.subject(),
            ROUTE,
            scope.hash(),
            "fit:desc,weight:desc,id:asc",
            "match-v1",
            payload
        );
        assertError(
            () -> service.recommendJobs(CANDIDATE, Map.of("cursor", new String[] { forged })),
            ApiErrorCode.INVALID_CURSOR
        );
    }

    @Test
    void handlesUnavailableModelScopeChangesCrossCandidateReplayMissingTxManagerAndNonReflectedParams() {
        var evidence = candidate(1L, "Da Nang", "MID");
        when(repository.findLiveCandidateEvidence(ACCOUNT)).thenReturn(Optional.of(evidence));
        when(repository.loadEligibleJobCandidates(eq(evidence), any(), eq(200))).thenReturn(
            List.of(
                new JobCandidate(job(JOB_BEST, List.of(req())), BigDecimal.ZERO),
                new JobCandidate(job(JOB_LOW_HEX, List.of(req())), BigDecimal.ZERO)
            )
        );
        String validCursor = service
            .recommendJobs(CANDIDATE, Map.of("limit", new String[] { "1" }))
            .page()
            .nextCursor();
        assertThat(validCursor).isNotBlank();

        // Unknown arbitrary param must map to fixed "query" field and never reflect caller input.
        assertThatThrownBy(() ->
            service.recommendJobs(CANDIDATE, Map.of("secretParam", new String[] { "1" }))
        ).isInstanceOfSatisfying(ApiException.class, error -> {
            assertThat(error.code()).isEqualTo(ApiErrorCode.INVALID_VALUE);
            assertThat(error.fieldErrors())
                .singleElement()
                .satisfies(detail -> assertThat(detail.field()).isEqualTo("query"));
        });

        // Cross-candidate cursor replay rejected.
        UUID otherAccount = UUID.fromString("10000000-0000-4000-8000-000000000099");
        var otherCandidate = new AuthenticatedPrincipal(
            new ActorView(otherAccount, ActorRole.CANDIDATE),
            UUID.randomUUID(),
            0
        );
        when(repository.findLiveCandidateEvidence(otherAccount)).thenReturn(Optional.of(evidence));
        assertError(
            () -> service.recommendJobs(otherCandidate, Map.of("cursor", new String[] { validCursor })),
            ApiErrorCode.INVALID_CURSOR
        );

        // ProfileId change invalidates cursor.
        UUID recreatedProfile = UUID.fromString("11000000-0000-4000-8000-000000000099");
        when(repository.findLiveCandidateEvidence(ACCOUNT)).thenReturn(
            Optional.of(new CandidateEvidence(recreatedProfile, 1L, "Da Nang", "MID", evidence.skills()))
        );
        assertError(
            () -> service.recommendJobs(CANDIDATE, Map.of("cursor", new String[] { validCursor })),
            ApiErrorCode.INVALID_CURSOR
        );
        when(repository.findLiveCandidateEvidence(ACCOUNT)).thenReturn(Optional.of(evidence));

        // Model space change and model dimensions change both invalidate cursor.
        when(router.activeEmbeddingModelSpace()).thenReturn("mock:other:v1:1536");
        assertError(
            () -> service.recommendJobs(CANDIDATE, Map.of("cursor", new String[] { validCursor })),
            ApiErrorCode.INVALID_CURSOR
        );
        when(router.activeEmbeddingModelSpace()).thenReturn(SPACE);
        when(router.activeEmbeddingDimensions()).thenReturn(768);
        assertError(
            () -> service.recommendJobs(CANDIDATE, Map.of("cursor", new String[] { validCursor })),
            ApiErrorCode.INVALID_CURSOR
        );
        when(router.activeEmbeddingDimensions()).thenReturn(1536);

        // Recommendation pool size change invalidates cursor.
        var smallerPool = createService(50);
        assertError(
            () -> smallerPool.recommendJobs(CANDIDATE, Map.of("cursor", new String[] { validCursor })),
            ApiErrorCode.INVALID_CURSOR
        );

        // activeModel == null fallback loads candidates with null model and degrades semantic cleanly.
        when(router.activeEmbeddingModelSpace()).thenReturn(null);
        when(repository.loadEligibleJobCandidates(eq(evidence), eq(null), eq(200))).thenReturn(
            List.of(new JobCandidate(job(JOB_BEST, List.of(req())), null))
        );
        var noModel = service.recommendJobs(CANDIDATE, Map.of());
        assertThat(noModel.items()).hasSize(1);
        assertThat(noModel.items().getFirst().fit().evidence()).contains("semantic: UNAVAILABLE");

        // Missing PlatformTransactionManager fails closed with 503 SEARCH_UNAVAILABLE.
        var noTxBeans = new StaticListableBeanFactory();
        var withoutTx = new JobRecommendationService(
            repository,
            sessions,
            new SemanticQueryEmbedding(router, provider),
            new RecommendationCursor(hmac),
            new SearchProperties(100, 200),
            noTxBeans.getBeanProvider(PlatformTransactionManager.class)
        );
        assertError(() -> withoutTx.recommendJobs(CANDIDATE, Map.of()), ApiErrorCode.SEARCH_UNAVAILABLE);
    }

    private static CandidateEvidence candidate(long revision, String location, String band) {
        return new CandidateEvidence(
            PROFILE,
            revision,
            location,
            band,
            Map.of(new SkillKey(SKILL, "mvp-1"), new CandidateSkillFact(SKILL, "mvp-1", "SUPPORTED", "SQL"))
        );
    }

    private static JobPublic.Requirement req() {
        return new JobPublic.Requirement(SKILL, "mvp-1", "REQUIRED", null);
    }

    private static JobPublic job(UUID id, List<JobPublic.Requirement> reqs) {
        return new JobPublic(
            id,
            COMPANY,
            "Synthetic Role",
            "Description",
            "Requirements",
            reqs,
            "Da Nang",
            "FULL_TIME",
            "MID",
            Instant.EPOCH,
            1L
        );
    }

    private static void assertError(Runnable work, ApiErrorCode expected) {
        assertThatThrownBy(work::run).isInstanceOfSatisfying(ApiException.class, error ->
            assertThat(error.code()).isEqualTo(expected)
        );
    }
}
