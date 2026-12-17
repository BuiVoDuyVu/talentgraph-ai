package com.talentgraph.ai.discovery;

import com.talentgraph.ai.discovery.JdbcKeywordSearchRepository.Key;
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

    record Scope(String subject, String route, SearchFilters filters, Model model) {
        boolean ranked() {
            return filters.query() != null;
        }

        String sort() {
            if (!ranked()) return "id:asc";
            return model == null ? "fts_rank:desc,id:asc" : "cosine:asc,id:asc";
        }

        String version() {
            return model == null ? "v1" : "semantic-cosine-1";
        }

        String hash() {
            String hash = filters.filtersHash();
            return model == null
                ? hash
                : KeysetCursor.sha256Hex(hash + "\0" + model.space() + "\0" + model.dimensions());
        }
    }

    record Continuation(Key semantic, Key fallback) {}

    Continuation preflight(Scope keyword, Scope semantic) {
        if (keyword.filters().cursor() == null) return new Continuation(null, null);
        if (semantic != null) {
            try {
                return new Continuation(decode(semantic), null);
            } catch (ApiException badSemantic) {
                if (badSemantic.code() != ApiErrorCode.INVALID_CURSOR) throw badSemantic;
            }
        }
        return new Continuation(null, decode(keyword));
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
            return rankedKey(value, scope.model() != null);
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
