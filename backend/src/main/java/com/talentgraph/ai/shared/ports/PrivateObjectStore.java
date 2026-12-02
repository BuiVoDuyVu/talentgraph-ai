package com.talentgraph.ai.shared.ports;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.List;

/**
 * Private immutable object storage SPI implemented by the Resumes module.
 * Never constructs paths from caller filenames and never exposes public URLs.
 */
public interface PrivateObjectStore {

    record StagedObject(
            String objectKey,
            String contentDigest,
            int byteSize,
            Instant stagingDeadline) {}

    StagedObject stageStream(InputStream source, int maxBytes) throws IOException;

    void promoteToCommitted(String objectKey) throws IOException;

    void discardStaged(String objectKey);

    boolean existsCommitted(String objectKey);

    void deleteCommitted(String objectKey) throws IOException;

    List<String> listExpiredStagingKeys(Instant cutoff);
}
