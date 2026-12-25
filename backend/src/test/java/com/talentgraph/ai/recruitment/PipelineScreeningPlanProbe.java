package com.talentgraph.ai.recruitment;

/**
 * Test-only bridge exposing the exact package-private SQL constant used by
 * {@link PipelineService#getJobScreeningSummary} for EXPLAIN verification.
 */
public final class PipelineScreeningPlanProbe {

    private PipelineScreeningPlanProbe() {}

    public static String jobScreeningSummarySql() {
        return PipelineService.JOB_SCREENING_SUMMARY_SQL;
    }
}
