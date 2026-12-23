package com.talentgraph.ai.resumes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.talentgraph.ai.resumes.parsing.ParserProperties;
import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.KeysetCursor;
import java.nio.file.Path;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.transaction.PlatformTransactionManager;

class ResumeAdmissionPolicyTest {

    @Test
    void publicDemoReadOnlyDeniesUploadSlotWith403RoleDenied(@TempDir Path tempDir) {
        MockEnvironment env = new MockEnvironment()
            .withProperty("app.synthetic.manifest-hmac-key", "policy-test-key")
            .withProperty("app.cursor.hmac-key", "policy-cursor-key");
        env.setActiveProfiles("test");
        var mapper = new ObjectMapper();
        var props = new StorageProperties("local", tempDir.toString(), 10_485_760, 2, 3600, true);
        var store = new LocalPrivateObjectStore(props, Clock.systemUTC());
        var verifier = new SyntheticFixtureAdmissionVerifier(mapper, env);
        var cursors = new KeysetCursor(mapper, env);
        var beanFactory = new StaticListableBeanFactory();
        var service = new ResumeService(
            null,
            beanFactory.getBeanProvider(PlatformTransactionManager.class),
            null,
            store,
            new UploadContentValidator(),
            verifier,
            props,
            ParserProperties.defaults(),
            cursors,
            Clock.systemUTC(),
            org.mockito.Mockito.mock(com.talentgraph.ai.resumes.messaging.OutboxWriter.class)
        );

        var err = assertThrows(ApiException.class, service::acquireUploadSlot);
        assertThat(err.code()).isEqualTo(ApiErrorCode.ROLE_DENIED);
    }
}
