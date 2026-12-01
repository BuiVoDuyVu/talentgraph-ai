package com.talentgraph.ai.recruitment;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class RecruitmentModels {
    private RecruitmentModels() {}

    public static final Set<String> EXPERIENCE_BANDS = Set.of("ENTRY", "MID", "SENIOR");
    public static final Set<String> EMPLOYMENT_TYPES = Set.of("INTERN", "FULL_TIME", "PART_TIME", "CONTRACT");
    public static final Set<String> REQUIREMENT_PRIORITIES = Set.of("REQUIRED", "PREFERRED");
    public static final Set<String> JOB_STATES = Set.of("DRAFT", "PUBLISHED", "CLOSED");

    public record CompanyPublic(UUID companyId, String name, String description) {}

    public record CompanyView(UUID companyId, String name, String description, long revision) {}

    public record CompanyControlView(UUID companyId, String name, boolean enabled, long revision) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record JobRequirement(
            UUID canonicalSkillId,
            String taxonomyVersion,
            String priority,
            String minimumLevel) {}

    public record JobInput(
            String title,
            String description,
            String requirementsText,
            List<JobRequirement> requirements,
            String location,
            String employmentType,
            String experienceBand) {}

    public record JobPublic(
            UUID jobId,
            UUID companyId,
            String title,
            String description,
            String requirementsText,
            List<JobRequirement> requirements,
            String location,
            String employmentType,
            String experienceBand,
            Instant publishedAt,
            long contentRevision) {}

    public record JobView(
            UUID jobId,
            UUID companyId,
            String title,
            String description,
            String requirementsText,
            List<JobRequirement> requirements,
            String location,
            String employmentType,
            String experienceBand,
            String state,
            long rowRevision,
            long contentRevision,
            Long clearedContentRevision,
            Instant publishedAt,
            Instant closedAt) {}

    public record JobModerationOutcome(
            UUID jobId,
            String state,
            long rowRevision,
            long contentRevision,
            Long clearedContentRevision) {}

    public static String authorizedProjectionText(String title, String description,
                                                  String requirementsText, String location) {
        return title + "\n" + location + "\n" + description + "\n" + requirementsText;
    }
}
