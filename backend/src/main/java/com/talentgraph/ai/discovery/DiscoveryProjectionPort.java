package com.talentgraph.ai.discovery;

import com.talentgraph.ai.discovery.DiscoveryProjectionRepository.Owner;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Owning Discovery write boundary invoked synchronously inside Profile and Recruitment transactions
 * so opt-out, edits, closure, suppression, and company enable/disable update projections atomically.
 */
@Service
public class DiscoveryProjectionPort {

    // Earlier job projections used free text. Search only reads the canonical, redacted version.
    public static final String PROJECTION_VERSION = "v2";

    public record SkillTriple(String taxonomyVersion, UUID canonicalSkillId, String value) {}

    public record JobRequirementTriple(String taxonomyVersion, UUID canonicalSkillId, String priority) {}

    private final DiscoveryProjectionRepository repository;

    DiscoveryProjectionPort(DiscoveryProjectionRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void invalidateProfileProjection(UUID profileId) {
        repository.invalidate(Owner.PROFILE, profileId);
    }

    /** The owning transaction supplies only live, owner-confirmed SUPPORTED skill facts. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void upsertProfileProjection(
        UUID profileId,
        long sourceRevision,
        String headline,
        String location,
        String experienceBand,
        List<SkillTriple> skills
    ) {
        repository.upsert(
            Owner.PROFILE,
            profileId,
            sourceRevision,
            CanonicalProjectionSerializer.profile(headline, location, experienceBand, skills)
        );
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void upsertJobProjection(
        UUID jobId,
        long contentRevision,
        String title,
        String description,
        String requirementsText,
        List<JobRequirementTriple> requirements,
        String location,
        String employmentType,
        String experienceBand
    ) {
        repository.upsert(
            Owner.JOB,
            jobId,
            contentRevision,
            CanonicalProjectionSerializer.job(
                title,
                description,
                requirementsText,
                requirements,
                location,
                employmentType,
                experienceBand
            )
        );
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void invalidateJobProjection(UUID jobId) {
        repository.invalidate(Owner.JOB, jobId);
    }

    /**
     * Invalidates search_document projections for pre-locked job IDs in deterministic search_document.id ASC order
     * without reading Recruitment's job table from Discovery (TG19-H-2).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void invalidateJobProjections(List<UUID> sortedJobIds) {
        if (sortedJobIds != null && !sortedJobIds.isEmpty()) {
            repository.invalidateJobs(sortedJobIds);
        }
    }
}
