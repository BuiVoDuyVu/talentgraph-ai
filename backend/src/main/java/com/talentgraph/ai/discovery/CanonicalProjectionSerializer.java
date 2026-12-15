package com.talentgraph.ai.discovery;

import static com.talentgraph.ai.shared.api.ContractValidation.isCanonicalTaxonomyVersion;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.talentgraph.ai.discovery.DiscoveryProjectionPort.JobRequirementTriple;
import com.talentgraph.ai.discovery.DiscoveryProjectionPort.SkillTriple;
import com.talentgraph.ai.shared.api.KeysetCursor;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class CanonicalProjectionSerializer {

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final Comparator<Triple> TRIPLE_ORDER = Comparator.comparing(Triple::taxonomyVersion)
        .thenComparing(triple -> triple.canonicalSkillId().toString())
        .thenComparing(Triple::text, Comparator.nullsFirst(Comparator.naturalOrder()));

    private CanonicalProjectionSerializer() {}

    record Document(
        String authorizedText,
        String contentHash,
        String ftsText,
        List<UUID> canonicalSkillIds,
        String experienceBand,
        String location,
        String employmentType
    ) {}

    private record Identity(String taxonomyVersion, UUID canonicalSkillId) {}

    private record Triple(String taxonomyVersion, UUID canonicalSkillId, String text) {}

    static Document profile(
        String headline,
        String location,
        String experienceBand,
        List<SkillTriple> skills
    ) {
        String safeHeadline = ProjectionText.searchable(headline);
        String safeLocation = ProjectionText.searchable(location);
        String band = ProjectionText.normalize(experienceBand);
        var triples = profileTriples(skills);
        var json = JSON.arrayNode().add(safeHeadline).add(safeLocation).add(band).add(tripleJson(triples));
        var fts = Stream.concat(
            Stream.of(safeHeadline, safeLocation, band),
            triples.stream().map(Triple::text)
        );
        return document(json, fts, triples, band, safeLocation, null);
    }

    private static List<Triple> profileTriples(List<SkillTriple> skills) {
        var ordered = ordered(
            skills
                .stream()
                .map(skill ->
                    new Triple(
                        skill.taxonomyVersion(),
                        skill.canonicalSkillId(),
                        ProjectionText.searchable(skill.value())
                    )
                )
        );
        return ordered
            .stream()
            .filter(triple -> triple.text() != null)
            .toList();
    }

    static Document job(
        String title,
        String description,
        String requirementsText,
        List<JobRequirementTriple> requirements,
        String location,
        String employmentType,
        String experienceBand
    ) {
        String safeTitle = ProjectionText.searchable(title);
        String safeDescription = ProjectionText.searchable(description);
        String safeRequirements = ProjectionText.searchable(requirementsText);
        String safeLocation = ProjectionText.searchable(location);
        String employment = ProjectionText.normalize(employmentType);
        String band = ProjectionText.normalize(experienceBand);
        var triples = ordered(
            requirements
                .stream()
                .map(requirement ->
                    new Triple(
                        requirement.taxonomyVersion(),
                        requirement.canonicalSkillId(),
                        ProjectionText.normalize(requirement.priority())
                    )
                )
        );
        var json = JSON.arrayNode()
            .add(safeTitle)
            .add(safeDescription)
            .add(safeRequirements)
            .add(tripleJson(triples))
            .add(safeLocation)
            .add(employment)
            .add(band);
        return document(
            json,
            Stream.of(safeTitle, safeLocation, safeDescription, safeRequirements, employment, band),
            triples,
            band,
            safeLocation,
            employment
        );
    }

    private static List<Triple> ordered(Stream<Triple> triples) {
        // Exclude malformed legacy identities without rewriting owner rows or merging them with valid identities.
        List<Triple> ordered = triples
            .filter(
                triple ->
                    triple.canonicalSkillId() != null && isCanonicalTaxonomyVersion(triple.taxonomyVersion())
            )
            .sorted(TRIPLE_ORDER)
            .toList();
        var seen = new HashSet<Identity>();
        for (Triple triple : ordered) {
            if (!seen.add(new Identity(triple.taxonomyVersion(), triple.canonicalSkillId()))) {
                throw new IllegalArgumentException("Duplicate canonical skill identity");
            }
        }
        return ordered;
    }

    private static ArrayNode tripleJson(List<Triple> triples) {
        var json = JSON.arrayNode();
        for (Triple triple : triples) {
            json.add(
                JSON.arrayNode()
                    .add(triple.taxonomyVersion())
                    .add(triple.canonicalSkillId().toString())
                    .add(triple.text())
            );
        }
        return json;
    }

    private static Document document(
        ArrayNode json,
        Stream<String> fields,
        List<Triple> triples,
        String experienceBand,
        String location,
        String employmentType
    ) {
        String canonical = json.toString();
        String hash = KeysetCursor.sha256Hex(DiscoveryProjectionPort.PROJECTION_VERSION + "\0" + canonical);
        String text = fields
            .filter(Objects::nonNull)
            .filter(field -> !field.isEmpty())
            .collect(Collectors.joining("\n"));
        List<UUID> ids = triples.stream().map(Triple::canonicalSkillId).distinct().toList();
        return new Document(canonical, hash, text, ids, experienceBand, location, employmentType);
    }
}
