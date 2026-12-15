package com.talentgraph.ai.shared.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TaxonomyVersionValidationTest {

    @Test
    void acceptsCanonicalTokensWithoutChangingCaseOrPunctuation() {
        for (String token : List.of("v", "demo-1", "MVP_v2.0", "x".repeat(64))) {
            assertThat(ContractValidation.requireTaxonomyVersion(TextNode.valueOf(token))).isEqualTo(token);
            assertThat(ContractValidation.optionalTaxonomyVersion(TextNode.valueOf(token))).isEqualTo(token);
        }
    }

    @ParameterizedTest(name = "noncanonical token {index}")
    @ValueSource(
        strings = {
            "", " demo-1", "demo-1 ", "demo  1", "demo\u200B-1", "demo\u00A01", "demo\uD800-1", "demo@1",
        }
    )
    void rejectsNonCanonicalTextAtBothBoundaries(String raw) {
        assertRejected(TextNode.valueOf(raw));
    }

    @Test
    void distinguishesAbsentOptionalValueFromMalformedValue() {
        assertThat(ContractValidation.optionalTaxonomyVersion(null)).isNull();
        assertThat(ContractValidation.optionalTaxonomyVersion(NullNode.getInstance())).isNull();
        assertThat(ContractValidation.optionalTaxonomyVersion(MissingNode.getInstance())).isNull();
        assertThatThrownBy(() -> ContractValidation.requireTaxonomyVersion(null)).isInstanceOfSatisfying(
            ApiException.class,
            TaxonomyVersionValidationTest::assertInvalidField
        );
        assertThatThrownBy(() ->
            ContractValidation.requireTaxonomyVersion(NullNode.getInstance())
        ).isInstanceOfSatisfying(ApiException.class, TaxonomyVersionValidationTest::assertInvalidField);
        assertRejected(TextNode.valueOf("x".repeat(65)));
        assertRejected(IntNode.valueOf(1));
    }

    private static void assertRejected(JsonNode node) {
        assertThatThrownBy(() -> ContractValidation.requireTaxonomyVersion(node)).isInstanceOfSatisfying(
            ApiException.class,
            TaxonomyVersionValidationTest::assertInvalidField
        );
        assertThatThrownBy(() -> ContractValidation.optionalTaxonomyVersion(node)).isInstanceOfSatisfying(
            ApiException.class,
            TaxonomyVersionValidationTest::assertInvalidField
        );
    }

    private static void assertInvalidField(ApiException error) {
        assertThat(error.code()).isEqualTo(ApiErrorCode.INVALID_VALUE);
        assertThat(error.fieldErrors())
            .extracting(FieldErrorDetail::field)
            .containsExactly("taxonomyVersion");
    }
}
