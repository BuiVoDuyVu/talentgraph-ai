package com.talentgraph.ai.identity;

import static com.talentgraph.ai.shared.api.ApiErrorCode.*;
import com.talentgraph.ai.shared.api.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Locale;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;
import org.springframework.stereotype.Component;

@Component
class Passwords {
    private static final Pattern PHC = Pattern.compile(
            "[$]argon2id[$]v=(16|19)[$]m=([0-9]+),t=([0-9]+),p=([0-9]+)[$]([A-Za-z0-9+/]+)[$]([A-Za-z0-9+/]+)");
    private final Semaphore slots = new Semaphore(2);
    private final SecureRandom random = new SecureRandom();

    static String login(String raw) {
        if (raw == null || raw.codePoints().anyMatch(Character::isISOControl)) throw invalid();
        String login = raw.replaceAll("^ +| +$", "").toLowerCase(Locale.ROOT);
        if (!login.matches("[a-z0-9][a-z0-9._@-]{2,127}") ||
                (login.contains("@") && !login.matches("[^@]+@[^@]+[.]invalid"))) throw invalid();
        return login;
    }

    static void validate(String value, int minimum) {
        if (value == null) throw invalid();
        int length = value.codePointCount(0, value.length());
        if (length < minimum || length > 256 || !StandardCharsets.UTF_8.newEncoder().canEncode(value)) throw invalid();
    }

    static ApiException invalid() { return new ApiException(INVALID_VALUE, null); }

    <T> T bounded(Supplier<T> work) {
        if (!slots.tryAcquire()) throw new ApiException(TEMPORARILY_UNAVAILABLE, 1);
        try { return work.get(); } finally { slots.release(); }
    }

    private record Cost(int version, int memory, int passes, int lanes, byte[] salt, int size) {
        boolean current() {
            return version == 19 && memory == 65536 && passes == 3 && lanes == 1 && salt.length == 16 && size == 32;
        }

        byte[] derive(String value) {
            var parameters = new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                    .withVersion(version).withMemoryAsKB(memory).withIterations(passes)
                    .withParallelism(lanes).withSalt(salt).build();
            byte[] input = value.getBytes(StandardCharsets.UTF_8);
            try {
                var generator = new Argon2BytesGenerator();
                generator.init(parameters);
                byte[] output = new byte[size];
                generator.generateBytes(input, output);
                return output;
            } finally {
                Arrays.fill(input, (byte)0);
                parameters.clear();
            }
        }
    }

    private record Stored(Cost cost, byte[] hash) {
        static Stored parse(String digest) {
            var parts = PHC.matcher(digest);
            if (!parts.matches()) throw new ApiException(TEMPORARILY_UNAVAILABLE, 5);
            var decoder = Base64.getDecoder();
            byte[] salt = decoder.decode(parts.group(5)), hash = decoder.decode(parts.group(6));
            var cost = new Cost(Integer.parseInt(parts.group(1)), Integer.parseInt(parts.group(2)),
                    Integer.parseInt(parts.group(3)), Integer.parseInt(parts.group(4)), salt, hash.length);
            return new Stored(cost, hash);
        }
    }

    String hash(String value) {
        return bounded(() -> {
            byte[] salt = new byte[16];
            random.nextBytes(salt);
            var cost = new Cost(19,65536,3,1,salt,32);
            var encoder = Base64.getEncoder().withoutPadding();
            return "$argon2id$v=19$m=65536,t=3,p=1$" + encoder.encodeToString(salt) + "$" + encoder.encodeToString(cost.derive(value));
        });
    }

    boolean matches(String value, String digest) {
        if (digest == null) {
            hash(value);
            return false;
        }
        return bounded(() -> {
            var stored = Stored.parse(digest);
            return MessageDigest.isEqual(stored.hash(), stored.cost().derive(value));
        });
    }

    boolean needsUpgrade(String digest) { return !Stored.parse(digest).cost().current(); }
}
