package com.talentgraph.ai.discovery;

import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.Key;
import com.talentgraph.ai.discovery.ReciprocalRankFusion.FusedEntry;
import com.talentgraph.ai.discovery.ReciprocalRankFusion.RrfScore;
import com.talentgraph.ai.discovery.SemanticQueryEmbedding.Model;
import com.talentgraph.ai.shared.api.ApiErrorCode;
import com.talentgraph.ai.shared.api.ApiException;
import com.talentgraph.ai.shared.api.ContractValidation;
import com.talentgraph.ai.shared.api.KeysetCursor;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

@Component
class SearchCursor {

    private static final BigDecimal MAX_COSINE_DISTANCE = BigDecimal.valueOf(2);
    private final KeysetCursor cursors;

    SearchCursor(KeysetCursor cursors) {
        this.cursors = cursors;
    }

    enum Mode {
        KEYWORD,
        SEMANTIC,
        HYBRID,
    }

    record Scope(String subject, String route, SearchFilters filters, Mode mode, Model model, int poolSize) {
        static Scope keyword(String subject, String route, SearchFilters filters) {
            return new Scope(subject, route, filters, Mode.KEYWORD, null, 0);
        }

        static Scope semantic(String subject, String route, SearchFilters filters, Model model) {
            return new Scope(subject, route, filters, Mode.SEMANTIC, model, 0);
        }

        static Scope hybrid(String subject, String route, SearchFilters filters, Model model, int poolSize) {
            return new Scope(subject, route, filters, Mode.HYBRID, model, poolSize);
        }

        boolean ranked() {
            return mode == Mode.HYBRID || filters.query() != null;
        }

        String sort() {
            if (mode == Mode.HYBRID) return "rrf:desc,id:asc";
            if (filters.query() == null) return "id:asc";
            return mode == Mode.SEMANTIC ? "cosine:asc,id:asc" : "fts_rank:desc,id:asc";
        }

        String version() {
            return switch (mode) {
                case KEYWORD -> "v1";
                case SEMANTIC -> "semantic-cosine-1";
                case HYBRID -> "hybrid-rrf-1";
            };
        }

        String hash() {
            String hash = filters.filtersHash();
            return switch (mode) {
                case KEYWORD -> hash;
                case SEMANTIC -> KeysetCursor.sha256Hex(
                    hash + "\0" + model.space() + "\0" + model.dimensions()
                );
                case HYBRID -> KeysetCursor.sha256Hex(
                    hash + "\0" + model.space() + "\0" + model.dimensions() + "\0" + poolSize
                );
            };
        }
    }

    record Continuation(Key semantic, FusedEntry hybrid, Key fallback) {}

    Continuation preflight(Scope keyword, Scope semantic) {
        if (keyword.filters().cursor() == null) return new Continuation(null, null, null);
        if (semantic != null) {
            try {
                return new Continuation(decode(semantic), null, null);
            } catch (ApiException badSemantic) {
                if (badSemantic.code() != ApiErrorCode.INVALID_CURSOR) throw badSemantic;
            }
        }
        return new Continuation(null, null, decode(keyword));
    }

    Continuation preflightHybrid(Scope keyword, Scope hybrid) {
        if (keyword.filters().cursor() == null) return new Continuation(null, null, null);
        if (hybrid != null) {
            try {
                return new Continuation(null, decodeHybrid(hybrid), null);
            } catch (ApiException badHybrid) {
                if (badHybrid.code() != ApiErrorCode.INVALID_CURSOR) throw badHybrid;
            }
        }
        return new Continuation(null, null, decode(keyword));
    }

    String encode(Scope scope, Key key) {
        String value = scope.ranked() ? key.rank().toPlainString() + "|" + key.id() : key.id().toString();
        return cursors.encode(
            scope.subject(),
            scope.route(),
            scope.hash(),
            scope.sort(),
            scope.version(),
            value
        );
    }

    String encodeHybrid(Scope scope, FusedEntry entry) {
        return cursors.encode(
            scope.subject(),
            scope.route(),
            scope.hash(),
            scope.sort(),
            scope.version(),
            entry.score().format() + "|" + entry.id()
        );
    }

    Key decode(Scope scope) {
        String value = cursors.decode(
            scope.filters().cursor(),
            scope.subject(),
            scope.route(),
            scope.hash(),
            scope.sort(),
            scope.version()
        );
        if (value == null) return null;
        try {
            if (!scope.ranked()) return new Key(ContractValidation.parseUuidParam(value, "cursor"), null);
            return rankedKey(value, scope.mode() == Mode.SEMANTIC);
        } catch (ApiException malformed) {
            throw invalid();
        }
    }

    FusedEntry decodeHybrid(Scope scope) {
        String value = cursors.decode(
            scope.filters().cursor(),
            scope.subject(),
            scope.route(),
            scope.hash(),
            scope.sort(),
            scope.version()
        );
        if (value == null) return null;
        String[] parts = value.split("\\|", -1);
        if (parts.length != 2) throw invalid();
        RrfScore score = RrfScore.parse(parts[0]);
        if (score == null) throw invalid();
        try {
            return new FusedEntry(ContractValidation.parseUuidParam(parts[1], "cursor"), score);
        } catch (ApiException malformed) {
            throw invalid();
        }
    }

    private static Key rankedKey(String value, boolean semantic) {
        String[] parts = value.split("\\|", -1);
        String pattern = semantic ? "[0-2]\\.[0-9]{6}" : "[0-9]{1,16}\\.[0-9]{6}";
        if (parts.length != 2 || !parts[0].matches(pattern)) throw invalid();
        BigDecimal rank = new BigDecimal(parts[0]);
        if (semantic && rank.compareTo(MAX_COSINE_DISTANCE) > 0) throw invalid();
        return new Key(ContractValidation.parseUuidParam(parts[1], "cursor"), rank);
    }

    static ApiException invalid() {
        return new ApiException(ApiErrorCode.INVALID_CURSOR, null);
    }
}
