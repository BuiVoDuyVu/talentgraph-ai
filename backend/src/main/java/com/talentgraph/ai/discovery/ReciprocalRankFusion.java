package com.talentgraph.ai.discovery;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class ReciprocalRankFusion {

    static final int RRF_K = 60;
    private static final BigInteger MAX_NUMERATOR = BigInteger.valueOf(2);
    private static final BigInteger MAX_DENOMINATOR = BigInteger.valueOf(RRF_K + 1L);

    private ReciprocalRankFusion() {}

    record RrfScore(long numerator, long denominator) implements Comparable<RrfScore> {
        RrfScore {
            if (
                numerator <= 0 ||
                denominator <= 0 ||
                gcd(numerator, denominator) != 1L ||
                !withinTwoListBound(numerator, denominator)
            ) {
                throw new IllegalArgumentException("Invalid canonical RRF score");
            }
        }

        static RrfScore ofRank(int rank) {
            if (rank < 1) throw new IllegalArgumentException("Rank must be positive");
            return new RrfScore(1L, Math.addExact((long) RRF_K, rank));
        }

        static RrfScore ofRanks(int firstRank, int secondRank) {
            if (firstRank < 1 || secondRank < 1) {
                throw new IllegalArgumentException("Ranks must be positive");
            }
            long firstDen = Math.addExact((long) RRF_K, firstRank);
            long secondDen = Math.addExact((long) RRF_K, secondRank);
            long rawNum = Math.addExact(firstDen, secondDen);
            long rawDen = Math.multiplyExact(firstDen, secondDen);
            long divisor = gcd(rawNum, rawDen);
            return new RrfScore(rawNum / divisor, rawDen / divisor);
        }

        static RrfScore parse(String token) {
            if (token == null) return null;
            String[] parts = token.split("/", -1);
            if (
                parts.length != 2 ||
                !parts[0].matches("[1-9][0-9]{0,12}") ||
                !parts[1].matches("[1-9][0-9]{0,12}")
            ) {
                return null;
            }
            long num = Long.parseLong(parts[0]);
            long den = Long.parseLong(parts[1]);
            if (gcd(num, den) != 1L || !withinTwoListBound(num, den)) return null;
            return new RrfScore(num, den);
        }

        String format() {
            return numerator + "/" + denominator;
        }

        @Override
        public int compareTo(RrfScore other) {
            return BigInteger.valueOf(numerator)
                .multiply(BigInteger.valueOf(other.denominator))
                .compareTo(BigInteger.valueOf(other.numerator).multiply(BigInteger.valueOf(denominator)));
        }

        private static boolean withinTwoListBound(long num, long den) {
            return (
                BigInteger.valueOf(num)
                    .multiply(MAX_DENOMINATOR)
                    .compareTo(BigInteger.valueOf(den).multiply(MAX_NUMERATOR)) <=
                0
            );
        }

        private static long gcd(long a, long b) {
            long x = a;
            long y = b;
            while (y != 0L) {
                long next = x % y;
                x = y;
                y = next;
            }
            return x;
        }
    }

    record FusedEntry(UUID id, RrfScore score) implements Comparable<FusedEntry> {
        @Override
        public int compareTo(FusedEntry other) {
            int byScore = other.score.compareTo(this.score);
            return byScore != 0 ? byScore : compareUnsigned(this.id, other.id);
        }
    }

    static List<FusedEntry> fuse(List<UUID> keywordIds, List<UUID> semanticIds, int poolSize) {
        if (poolSize < 1) throw new IllegalArgumentException("Pool size must be positive");
        Map<UUID, Integer> keywordRanks = rankUnique(keywordIds, poolSize);
        Map<UUID, Integer> semanticRanks = rankUnique(semanticIds, poolSize);
        if (keywordRanks.isEmpty() && semanticRanks.isEmpty()) return List.of();
        Set<UUID> universe = new LinkedHashSet<>(keywordRanks.keySet());
        universe.addAll(semanticRanks.keySet());
        List<FusedEntry> fused = new ArrayList<>(universe.size());
        for (UUID id : universe) {
            Integer keywordRank = keywordRanks.get(id);
            Integer semanticRank = semanticRanks.get(id);
            RrfScore score;
            if (keywordRank != null && semanticRank != null) {
                score = RrfScore.ofRanks(keywordRank, semanticRank);
            } else if (keywordRank != null) {
                score = RrfScore.ofRank(keywordRank);
            } else {
                score = RrfScore.ofRank(semanticRank);
            }
            fused.add(new FusedEntry(id, score));
        }
        Collections.sort(fused);
        return List.copyOf(fused);
    }

    static List<FusedEntry> after(List<FusedEntry> fused, FusedEntry cursor) {
        if (cursor == null) return fused;
        List<FusedEntry> tail = new ArrayList<>(fused.size());
        for (FusedEntry entry : fused) {
            if (entry.compareTo(cursor) > 0) tail.add(entry);
        }
        return List.copyOf(tail);
    }

    static int compareUnsigned(UUID left, UUID right) {
        int msb = Long.compareUnsigned(left.getMostSignificantBits(), right.getMostSignificantBits());
        return msb != 0
            ? msb
            : Long.compareUnsigned(left.getLeastSignificantBits(), right.getLeastSignificantBits());
    }

    private static Map<UUID, Integer> rankUnique(List<UUID> ids, int poolSize) {
        if (ids == null || ids.isEmpty()) return Map.of();
        Map<UUID, Integer> ranks = new LinkedHashMap<>();
        for (UUID id : ids) {
            if (id == null || ranks.containsKey(id)) continue;
            ranks.put(id, ranks.size() + 1);
            if (ranks.size() == poolSize) break;
        }
        return ranks;
    }
}
