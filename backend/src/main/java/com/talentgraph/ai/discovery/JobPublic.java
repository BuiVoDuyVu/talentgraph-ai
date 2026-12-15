package com.talentgraph.ai.discovery;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

record JobPublic(
    UUID jobId,
    UUID companyId,
    String title,
    String description,
    String requirementsText,
    List<Requirement> requirements,
    String location,
    String employmentType,
    String experienceBand,
    Instant publishedAt,
    long contentRevision
) {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Requirement(UUID canonicalSkillId, String taxonomyVersion, String priority, String minimumLevel) {}
}
