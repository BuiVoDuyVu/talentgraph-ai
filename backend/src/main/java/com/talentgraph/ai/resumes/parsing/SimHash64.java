package com.talentgraph.ai.resumes.parsing;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Deterministic 64-bit Charikar SimHash over TF-weighted lowercase Unicode tokens for
 * privacy-preserving owner-scoped near-duplicate revision detection (ADR-016 / FR-27).
 */
public final class SimHash64 {
    private SimHash64() {}

    public static long compute(String normalizedText) {
        List<String> tokens = tokenize(normalizedText);
        if (tokens.isEmpty()) {
            return 0L;
        }
        int[] weights = new int[64];
        MessageDigest md = sha256();
        for (String token : tokens) {
            md.reset();
            byte[] hash = md.digest(token.getBytes(StandardCharsets.UTF_8));
            long h = ByteBuffer.wrap(hash, 0, 8).getLong();
            for (int bit = 0; bit < 64; bit++) {
                if (((h >>> bit) & 1L) != 0L) {
                    weights[bit]++;
                } else {
                    weights[bit]--;
                }
            }
        }
        long fingerprint = 0L;
        for (int bit = 0; bit < 64; bit++) {
            if (weights[bit] >= 0) {
                fingerprint |= (1L << bit);
            }
        }
        return fingerprint;
    }

    public static int hammingDistance(long a, long b) {
        return Long.bitCount(a ^ b);
    }

    static List<String> tokenize(String text) {
        if (text == null || text.isEmpty()) {
            return List.of();
        }
        List<String> tokens = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isLetterOrDigit(cp) || cp == '+' || cp == '#') {
                cur.appendCodePoint(cp);
            } else if (!cur.isEmpty()) {
                tokens.add(cur.toString().toLowerCase(Locale.ROOT));
                cur.setLength(0);
            }
        }
        if (!cur.isEmpty()) {
            tokens.add(cur.toString().toLowerCase(Locale.ROOT));
        }
        return tokens;
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
