package com.talentgraph.ai.discovery;

import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.ContractValidation;
import com.talentgraph.ai.shared.api.KeysetCursor;
import com.talentgraph.ai.shared.api.PageResponse;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class RecommendationCursor {

    private static final String SORT = "fit:desc,weight:desc,id:asc";
    private static final String VERSION = MatchingModels.SCORING_VERSION;
    private static final Set<String> ALLOWED_PARAMS = Set.of("limit", "cursor");
    private static final BigDecimal ONE = BigDecimal.ONE;

    private final KeysetCursor cursors;

    RecommendationCursor(KeysetCursor cursors) {
        this.cursors = cursors;
    }

    record PageArgs(int limit, String cursor) {
        static PageArgs parse(Map<String, String[]> params) {
            for (var entry : params.entrySet()) {
                if (!ALLOWED_PARAMS.contains(entry.getKey())) {
                    throw ApiException.invalidField("query");
                }
                String[] values = entry.getValue();
                if (values == null || values.length != 1) {
                    throw ApiException.invalidField(entry.getKey());
                }
            }
            String rawLimit = value(params, "limit");
            if (rawLimit != null && !rawLimit.matches("[1-9][0-9]{0,2}")) {
                throw ApiException.invalidField("limit");
            }
            int limit = PageResponse.parseLimit(rawLimit == null ? null : Integer.valueOf(rawLimit));
            String rawCursor = value(params, "cursor");
            if (rawCursor != null && rawCursor.isBlank()) {
                throw new ApiException(ApiErrorCode.INVALID_CURSOR, null);
            }
            return new PageArgs(limit, rawCursor);
        }

        private static String value(Map<String, String[]> params, String key) {
            String[] values = params.get(key);
            return values == null ? null : values[0];
        }
    }

    record Scope(
        String subject,
        String route,
        UUID profileId,
        long profileRevision,
        String modelSpace,
        Integer modelDimensions,
        int poolSize
    ) {
        String hash() {
            return KeysetCursor.sha256Hex(
                String.join(
                    "\0",
                    profileId.toString(),
                    Long.toString(profileRevision),
                    modelSpace == null ? "" : modelSpace,
                    modelDimensions == null ? "" : Integer.toString(modelDimensions),
                    Integer.toString(poolSize)
                )
            );
        }
    }

    record Key(boolean available, BigDecimal score, int availableWeight, UUID jobId) implements
        Comparable<Key> {
        @Override
        public int compareTo(Key other) {
            int byTier = Boolean.compare(other.available, this.available);
            if (byTier != 0) return byTier;
            if (this.available) {
                int byScore = other.score.compareTo(this.score);
                if (byScore != 0) return byScore;
                int byWeight = Integer.compare(other.availableWeight, this.availableWeight);
                if (byWeight != 0) return byWeight;
            }
            return ReciprocalRankFusion.compareUnsigned(this.jobId, other.jobId);
        }
    }

    String encode(Scope scope, Key key) {
        String tier = key.available() ? "1" : "0";
        String score = key.available() ? key.score().toPlainString() : "NONE";
        String value = tier + "|" + score + "|" + key.availableWeight() + "|" + key.jobId();
        return cursors.encode(scope.subject(), scope.route(), scope.hash(), SORT, VERSION, value);
    }

    Key decode(Scope scope, String rawCursor) {
        String value = cursors.decode(rawCursor, scope.subject(), scope.route(), scope.hash(), SORT, VERSION);
        if (value == null) return null;
        String[] parts = value.split("\\|", -1);
        if (parts.length != 4) throw invalid();
        boolean available;
        if ("1".equals(parts[0])) available = true;
        else if ("0".equals(parts[0])) available = false;
        else throw invalid();

        BigDecimal score;
        int weight;
        if (available) {
            if (!parts[1].matches("[01]\\.[0-9]{6}")) throw invalid();
            score = new BigDecimal(parts[1]);
            if (score.compareTo(ONE) > 0) throw invalid();
            if (!parts[2].matches("[1-9][0-9]{0,2}")) throw invalid();
            weight = Integer.parseInt(parts[2]);
            if (weight < 1 || weight > 100) throw invalid();
        } else {
            if (!"NONE".equals(parts[1]) || !"0".equals(parts[2])) throw invalid();
            score = null;
            weight = 0;
        }
        try {
            UUID jobId = ContractValidation.parseUuidParam(parts[3], "cursor");
            return new Key(available, score, weight, jobId);
        } catch (ApiException malformed) {
            throw invalid();
        }
    }

    static ApiException invalid() {
        return new ApiException(ApiErrorCode.INVALID_CURSOR, null);
    }
}
