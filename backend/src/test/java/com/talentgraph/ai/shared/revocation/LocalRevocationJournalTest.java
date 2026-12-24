package com.talentgraph.ai.shared.revocation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.transaction.PlatformTransactionManager;

class LocalRevocationJournalTest {

    @Test
    void rejectsIdenticalJournalAndOwnerPseudonymKeys(@TempDir Path tempDir) {
        MockEnvironment env = new MockEnvironment()
            .withProperty("app.revocation.journal-path", tempDir.resolve("revocations.log").toString())
            .withProperty("app.revocation.checkpoint-path", tempDir.resolve("checkpoint.json").toString())
            .withProperty("app.revocation.journal-hmac-key", "same-key-forbidden")
            .withProperty("app.revocation.owner-pseudonym-hmac-key", "same-key-forbidden");
        env.setActiveProfiles("test");
        var beanFactory = new StaticListableBeanFactory();
        assertThrows(IllegalStateException.class, () ->
            new LocalRevocationJournal(
                org.mockito.Mockito.mock(
                    com.talentgraph.ai.shared.ports.DiscoveryCacheInvalidationPort.class
                ),
                new ObjectMapper(),
                env,
                beanFactory.getBeanProvider(JdbcTemplate.class),
                beanFactory.getBeanProvider(PlatformTransactionManager.class)
            )
        );
    }

    @Test
    void detectsCorruptJournalFramingAndFailsClosed(@TempDir Path tempDir) throws Exception {
        Path journalFile = tempDir.resolve("revocations.log");
        Path checkpointFile = tempDir.resolve("checkpoint.json");
        MockEnvironment env = new MockEnvironment()
            .withProperty("app.revocation.journal-path", journalFile.toString())
            .withProperty("app.revocation.checkpoint-path", checkpointFile.toString())
            .withProperty("app.revocation.journal-hmac-key", "unit-journal-key")
            .withProperty("app.revocation.owner-pseudonym-hmac-key", "unit-owner-key");
        env.setActiveProfiles("test");

        var beanFactory = new StaticListableBeanFactory();
        var journal = new LocalRevocationJournal(
            org.mockito.Mockito.mock(com.talentgraph.ai.shared.ports.DiscoveryCacheInvalidationPort.class),
            new ObjectMapper(),
            env,
            beanFactory.getBeanProvider(JdbcTemplate.class),
            beanFactory.getBeanProvider(PlatformTransactionManager.class)
        );

        assertThat(journal.verifyAndReconcile()).isTrue();
        assertThat(journal.isReady()).isTrue();
        assertThat(journal.coverage(0)).isEqualTo(LocalRevocationJournal.Coverage.CURRENT);
        assertThat(journal.coverage(1)).isEqualTo(LocalRevocationJournal.Coverage.UNAVAILABLE);

        // Tampered MAC fails closed.
        Files.writeString(
            journalFile,
            "0".repeat(64) +
                " [1,1,\"DELETE_RESUME\",\"RESUME\",\"00000000-0000-4000-8000-000000000001\",\"rev:0\",\"2026-12-02T00:00:00Z\",null]\n",
            StandardCharsets.UTF_8
        );
        assertThat(journal.verifyAndReconcile()).isFalse();
        assertThat(journal.isReady()).isFalse();
        assertThat(journal.coverage(0)).isEqualTo(LocalRevocationJournal.Coverage.UNAVAILABLE);
    }
}
