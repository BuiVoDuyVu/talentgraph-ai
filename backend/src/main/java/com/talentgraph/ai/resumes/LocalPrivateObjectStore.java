package com.talentgraph.ai.resumes;

import static com.talentgraph.ai.shared.api.ApiErrorCode.OVERSIZED;

import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.ports.PrivateObjectStore;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/**
 * Local private immutable object store (TG-008). Uses server-generated opaque UUID locators only;
 * never constructs paths from caller filenames and never exposes objects over HTTP.
 */
@Service
public class LocalPrivateObjectStore implements PrivateObjectStore {
    private static final Pattern OBJECT_KEY_PATTERN =
            Pattern.compile("^objects/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");

    private final Path rootDir;
    private final Path stagingDir;
    private final Path objectsDir;
    private final Path multipartTmpDir;
    private final long stagingTtlSeconds;
    private final Clock clock;

    public LocalPrivateObjectStore(StorageProperties props, Clock clock) {
        this.rootDir = Path.of(props.localRoot()).toAbsolutePath().normalize();
        this.stagingDir = rootDir.resolve("staging").normalize();
        this.objectsDir = rootDir.resolve("objects").normalize();
        this.multipartTmpDir = rootDir.resolve("multipart-tmp").normalize();
        this.stagingTtlSeconds = props.stagingTtlSeconds();
        this.clock = clock;
        try {
            ensureDirectory(rootDir);
            ensureDirectory(stagingDir);
            ensureDirectory(objectsDir);
            ensureDirectory(multipartTmpDir);
        } catch (IOException ignored) {
            // Re-ensured before every write operation.
        }
    }

    @Override
    public StagedObject stageStream(InputStream source, int maxBytes) throws IOException {
        ensureDirectory(rootDir);
        ensureDirectory(stagingDir);
        ensureDirectory(objectsDir);

        UUID id = UUID.randomUUID();
        String objectKey = "objects/" + id;
        Path partPath = stagingPathFor(objectKey);

        MessageDigest sha256 = sha256Digest();
        int totalBytes = 0;
        byte[] buffer = new byte[8192];
        boolean completed = false;
        try (FileChannel channel = FileChannel.open(partPath,
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            int read;
            while ((read = source.read(buffer)) != -1) {
                if (read == 0) {
                    continue;
                }
                if (totalBytes + read > maxBytes) {
                    throw new ApiException(OVERSIZED, null);
                }
                sha256.update(buffer, 0, read);
                ByteBuffer bb = ByteBuffer.wrap(buffer, 0, read);
                while (bb.hasRemaining()) {
                    channel.write(bb);
                }
                totalBytes += read;
            }
            if (totalBytes == 0) {
                throw ApiException.invalidField("file");
            }
            channel.force(true);
            restrictFilePermissions(partPath);
            completed = true;
        } finally {
            if (!completed) {
                try {
                    Files.deleteIfExists(partPath);
                } catch (IOException ignored) {
                    // Best-effort cleanup of rejected staging file; reaper sweeps leftovers.
                }
            }
        }
        String digestHex = HexFormat.of().formatHex(sha256.digest());
        Instant fileMtime = Files.getLastModifiedTime(partPath).toInstant();
        Instant deadline = fileMtime.plusSeconds(stagingTtlSeconds);
        return new StagedObject(objectKey, digestHex, totalBytes, deadline);
    }

    public Path stagedFilePath(String objectKey) {
        return stagingPathFor(objectKey);
    }

    public Path committedFilePath(String objectKey) {
        return committedPathFor(objectKey);
    }

    @Override
    public void promoteToCommitted(String objectKey) throws IOException {
        Path staged = stagingPathFor(objectKey);
        Path committed = committedPathFor(objectKey);
        ensureDirectory(objectsDir);
        try {
            Files.move(staged, committed, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException atomicUnsupported) {
            Files.move(staged, committed);
        }
        restrictFilePermissions(committed);
    }

    @Override
    public void discardStaged(String objectKey) {
        if (objectKey == null || !OBJECT_KEY_PATTERN.matcher(objectKey).matches()) {
            return;
        }
        try {
            Files.deleteIfExists(stagingPathFor(objectKey));
        } catch (IOException ignored) {
            // Leftover staging file expires for the reaper.
        }
    }

    @Override
    public boolean existsCommitted(String objectKey) {
        if (objectKey == null || !OBJECT_KEY_PATTERN.matcher(objectKey).matches()) {
            return false;
        }
        return Files.isRegularFile(committedPathFor(objectKey));
    }

    @Override
    public void deleteCommitted(String objectKey) throws IOException {
        Path committed = committedPathFor(objectKey);
        Files.deleteIfExists(committed);
    }

    @Override
    public List<String> listExpiredStagingKeys(Instant cutoff) {
        if (!Files.isDirectory(stagingDir)) {
            return List.of();
        }
        List<String> expired = new ArrayList<>();
        try (Stream<Path> files = Files.list(stagingDir)) {
            files.filter(Files::isRegularFile).forEach(file -> {
                String name = file.getFileName().toString();
                if (!name.endsWith(".part")) {
                    return;
                }
                String uuidPart = name.substring(0, name.length() - 5);
                String candidateKey = "objects/" + uuidPart;
                if (!OBJECT_KEY_PATTERN.matcher(candidateKey).matches()) {
                    return;
                }
                try {
                    Instant mtime = Files.getLastModifiedTime(file).toInstant();
                    if (!mtime.isAfter(cutoff)) {
                        expired.add(candidateKey);
                    }
                } catch (IOException ignored) {
                    // Skip concurrently removed staging file.
                }
            });
        } catch (IOException ignored) {
            return List.of();
        }
        return expired;
    }

    private Path stagingPathFor(String objectKey) {
        String id = extractSafeUuid(objectKey);
        Path candidate = stagingDir.resolve(id + ".part").normalize();
        if (!candidate.startsWith(stagingDir)) {
            throw new IllegalArgumentException("Invalid object locator");
        }
        return candidate;
    }

    private Path committedPathFor(String objectKey) {
        String id = extractSafeUuid(objectKey);
        Path candidate = objectsDir.resolve(id + ".bin").normalize();
        if (!candidate.startsWith(objectsDir)) {
            throw new IllegalArgumentException("Invalid object locator");
        }
        return candidate;
    }

    private static String extractSafeUuid(String objectKey) {
        if (objectKey == null || !OBJECT_KEY_PATTERN.matcher(objectKey).matches()) {
            throw new IllegalArgumentException("Malformed private object key");
        }
        return objectKey.substring("objects/".length());
    }

    private static MessageDigest sha256Digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void ensureDirectory(Path dir) throws IOException {
        Files.createDirectories(dir);
        try {
            Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwx------"));
        } catch (UnsupportedOperationException ignored) {
            // Windows NTFS ACLs apply locally; Linux containers enforce 0700.
        }
    }

    private static void restrictFilePermissions(Path file) {
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException | IOException ignored) {
            // Best-effort 0600 on POSIX systems.
        }
    }
}
