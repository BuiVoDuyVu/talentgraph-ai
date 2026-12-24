package com.talentgraph.ai.discovery;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.talentgraph.ai.identity.ActorRole;
import com.talentgraph.ai.identity.ActorView;
import com.talentgraph.ai.identity.AuthenticatedPrincipal;
import com.talentgraph.ai.identity.LiveSessionReader;
import com.talentgraph.ai.shared.api.GlobalExceptionHandler;
import com.talentgraph.ai.shared.api.KeysetCursor;
import com.talentgraph.ai.shared.ports.CompanyScopeAuthorizer;
import com.talentgraph.ai.shared.ports.ProfileProjectionReader;
import java.time.Clock;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

class KeywordSearchServiceTest {

    @Test
    void reportsKeywordFailureWithoutDatabaseDetailsAndUsesAReadOnlyRepeatableSnapshot() throws Exception {
        UUID account = UUID.fromString("10000000-0000-4000-8000-000000000001");
        var principal = new AuthenticatedPrincipal(
            new ActorView(account, ActorRole.CANDIDATE),
            UUID.randomUUID(),
            0
        );
        var repository = mock(JdbcKeywordSearchRepository.class);
        when(repository.hasLiveProfile(account)).thenReturn(true);
        when(repository.jobs(any(), isNull())).thenThrow(
            new DataAccessResourceFailureException("fixture-private SQL")
        );
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        var factory = new StaticListableBeanFactory();
        factory.addBean("transactionManager", manager);
        var service = new KeywordSearchService(
            org.mockito.Mockito.mock(com.talentgraph.ai.discovery.cache.ScopedDiscoveryCache.class),
            org.mockito.Mockito.mock(DiscoveryCacheSnapshot.class),
            repository,
            mock(JdbcSemanticSearchRepository.class),
            mock(CompanyScopeAuthorizer.class),
            mock(ProfileProjectionReader.class),
            mock(LiveSessionReader.class),
            new SearchCursor(mock(KeysetCursor.class)),
            mock(SemanticQueryEmbedding.class),
            new SearchProperties(100, 200),
            factory.getBeanProvider(PlatformTransactionManager.class)
        );
        MockMvcBuilders.standaloneSetup(
            new DiscoveryController(
                mock(DiscoveryProfileReadService.class),
                service,
                mock(JobRecommendationService.class)
            )
        )
            .setControllerAdvice(new GlobalExceptionHandler(Clock.systemUTC()))
            .build()
            .perform(
                get("/api/v1/search/jobs")
                    .param("mode", "KEYWORD_ONLY")
                    .requestAttr("authenticatedPrincipal", principal)
            )
            .andExpect(status().isServiceUnavailable())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.errorCode").value("SEARCH_UNAVAILABLE"))
            .andExpect(jsonPath("$.message").value("Search temporarily unavailable."))
            .andExpect(jsonPath("$.retryable").value(true));
        verify(manager).getTransaction(
            argThat(
                definition ->
                    definition.isReadOnly() &&
                    definition.getIsolationLevel() == TransactionDefinition.ISOLATION_REPEATABLE_READ
            )
        );
        verify(manager).rollback(any());
    }
}
