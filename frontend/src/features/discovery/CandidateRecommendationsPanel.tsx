import { useCallback, useEffect, useRef, useState, type RefObject } from "react";
import { Link } from "react-router-dom";
import { Sparkles } from "lucide-react";
import { AlertBanner } from "../../components/ui/AlertBanner";
import { Button } from "../../components/ui/Button";
import { Card } from "../../components/ui/Card";
import { StatusBadge } from "../../components/ui/StatusBadge";
import {
  ApiFailure,
  type MatchComponent,
  type MatchExplanationView,
  type Page,
  type RecommendationView,
} from "../../lib/api";
import { useAuth } from "../auth/AuthProvider";

const COMPONENT_META = [
  ["skill", "Skill alignment", "45% hypothesis weight"],
  ["semantic", "Semantic similarity", "30% hypothesis weight"],
  ["experience", "Experience band", "20% hypothesis weight"],
  ["other", "Location & other", "5% hypothesis weight"],
] as const;

function formatUnitScore(component: MatchComponent): string {
  if (
    component.status === "AVAILABLE" &&
    typeof component.score === "number" &&
    Number.isFinite(component.score)
  ) {
    return `${component.score.toFixed(2)} / 1.00`;
  }
  if (component.status === "UNAVAILABLE") return "Unavailable";
  return "Unknown (not scored as 0)";
}

export function CandidateRecommendationsPanel({
  profileRevision,
  externalInspectJobId,
  externalInspectJobTitle,
  externalInspectTriggerRef,
  externalInspectSeq,
  onCorrelationId,
}: {
  profileRevision: number;
  externalInspectJobId?: string | null;
  externalInspectJobTitle?: string | null;
  externalInspectTriggerRef?: RefObject<HTMLButtonElement | null>;
  externalInspectSeq?: number;
  onCorrelationId?: (cid: string | null) => void;
}) {
  const { authedFetchWithMeta } = useAuth();
  const [items, setItems] = useState<RecommendationView[]>([]);
  const [cursor, setCursor] = useState<string | null>(null);
  const [hasPrior, setHasPrior] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [unavailable, setUnavailable] = useState(false);

  const [selectedJobId, setSelectedJobId] = useState<string | null>(null);
  const [selectedJobTitle, setSelectedJobTitle] = useState<string | null>(null);
  const [explainingJobId, setExplainingJobId] = useState<string | null>(null);
  const [explanation, setExplanation] = useState<MatchExplanationView | null>(null);
  const [explainError, setExplainError] = useState("");

  const listSeqRef = useRef(0);
  const explainSeqRef = useRef(0);
  const itemsRef = useRef<RecommendationView[]>([]);
  itemsRef.current = items;
  const lastExternalSeqRef = useRef(0);
  const explainHeadingRef = useRef<HTMLHeadingElement | null>(null);
  const triggerRef = useRef<HTMLButtonElement | null>(null);
  const onCidRef = useRef(onCorrelationId);
  onCidRef.current = onCorrelationId;

  const loadRecommendations = useCallback(
    async (nextCursor?: string) => {
      const seq = ++listSeqRef.current;
      setLoading(true);
      setError("");
      setUnavailable(false);
      try {
        const qs = new URLSearchParams({ limit: "20" });
        if (nextCursor) qs.set("cursor", nextCursor);
        const { data, correlationId } = await authedFetchWithMeta<Page<RecommendationView>>(
          `recommendations/jobs?${qs.toString()}`,
          { method: "GET" },
        );
        if (seq !== listSeqRef.current) return;
        if (correlationId) onCidRef.current?.(correlationId);
        setItems(Array.isArray(data?.items) ? data.items : []);
        setCursor(data?.page?.nextCursor ?? null);
        setHasPrior(Boolean(nextCursor));
      } catch (failure) {
        if (seq !== listSeqRef.current) return;
        const res = failure instanceof ApiFailure ? failure : null;
        if (res?.correlationId) onCidRef.current?.(res.correlationId);
        if (res?.status === 400 && res.detail?.errorCode === "INVALID_CURSOR") {
          setCursor(null);
          setHasPrior(false);
          setError("That recommendations page cursor expired after profile or model changes. Reload page 1.");
        } else if (res?.status === 503) {
          setUnavailable(true);
          setError("Recommendations are temporarily unavailable. Retry when retrieval recovers.");
        } else {
          setUnavailable(true);
          setError("Could not load AI matching recommendations. Try again.");
        }
      } finally {
        if (seq === listSeqRef.current) setLoading(false);
      }
    },
    [authedFetchWithMeta],
  );

  const inspectExplanation = useCallback(
    async (jobId: string, jobTitle?: string | null, trigger?: HTMLButtonElement | null) => {
      if (trigger !== undefined) triggerRef.current = trigger;
      const seq = ++explainSeqRef.current;
      setSelectedJobId(jobId);
      setSelectedJobTitle(jobTitle ?? null);
      setExplainingJobId(jobId);
      setExplainError("");
      setExplanation(null);
      try {
        const { data, correlationId } = await authedFetchWithMeta<MatchExplanationView>(
          `recommendations/jobs/${encodeURIComponent(jobId)}/explanation`,
          { method: "GET" },
        );
        if (seq !== explainSeqRef.current) return;
        if (correlationId) onCidRef.current?.(correlationId);
        setExplanation({
          ...data,
          gaps: Array.isArray(data?.gaps) ? data.gaps : [],
        });
      } catch (failure) {
        if (seq !== explainSeqRef.current) return;
        const res = failure instanceof ApiFailure ? failure : null;
        if (res?.correlationId) onCidRef.current?.(res.correlationId);
        if (res?.status === 404) {
          setExplainError("This job is no longer publicly visible and cannot be explained.");
        } else if (res?.status === 503) {
          setExplainError("Fit explanation is temporarily unavailable. Try again shortly.");
        } else {
          setExplainError("Could not load fit explanation and skill gaps.");
        }
      } finally {
        if (seq === explainSeqRef.current) setExplainingJobId(null);
      }
    },
    [authedFetchWithMeta],
  );

  const closeExplanation = useCallback(() => {
    explainSeqRef.current++;
    setSelectedJobId(null);
    setSelectedJobTitle(null);
    setExplainingJobId(null);
    setExplanation(null);
    setExplainError("");
    triggerRef.current?.focus();
  }, []);

  useEffect(() => {
    explainSeqRef.current++;
    setSelectedJobId(null);
    setSelectedJobTitle(null);
    setExplainingJobId(null);
    setExplanation(null);
    setExplainError("");
    void loadRecommendations();
    return () => {
      listSeqRef.current++;
      explainSeqRef.current++;
    };
  }, [loadRecommendations, profileRevision]);

  useEffect(() => {
    if (!externalInspectJobId || !externalInspectSeq || externalInspectSeq === lastExternalSeqRef.current) {
      return;
    }
    lastExternalSeqRef.current = externalInspectSeq;
    const matched = itemsRef.current.find((item) => item.job.jobId === externalInspectJobId);
    void inspectExplanation(
      externalInspectJobId,
      externalInspectJobTitle ?? matched?.job.title ?? null,
      externalInspectTriggerRef?.current ?? null,
    );
  }, [
    externalInspectJobId,
    externalInspectJobTitle,
    externalInspectTriggerRef,
    externalInspectSeq,
    inspectExplanation,
  ]);

  useEffect(() => {
    if ((explanation || explainError) && selectedJobId) {
      explainHeadingRef.current?.focus();
    }
  }, [explanation, explainError, selectedJobId]);

  useEffect(() => {
    if (!selectedJobId) return;
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        event.preventDefault();
        closeExplanation();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [selectedJobId, closeExplanation]);

  return (
    <Card id="cand-recommendations" aria-busy={loading}>
      <div className="inspector-dark rounded-r-md bg-navy-deep p-4 text-surface">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div className="grid min-w-0 gap-1">
            <div className="flex flex-wrap items-center gap-2">
              <Sparkles size={18} aria-hidden="true" className="text-cyan" />
              <h2 className="text-surface">AI Matching &amp; Skill Gap Analysis</h2>
            </div>
            <p className="text-sm text-lavender">
              Advisory evidence-backed fit using uncalibrated hypothesis weights (45% skill / 30% semantic /
              20% experience / 5% other). Unknown or unavailable inputs are never scored as zero, scores are
              not hiring probabilities, and recommendations never change application stages.
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <Button variant="secondary" disabled={loading} onClick={() => void loadRecommendations()}>
              Refresh matches
            </Button>
            {hasPrior && (
              <Button variant="secondary" disabled={loading} onClick={() => void loadRecommendations()}>
                First page
              </Button>
            )}
            {cursor && (
              <Button variant="secondary" disabled={loading} onClick={() => void loadRecommendations(cursor)}>
                Next page
              </Button>
            )}
          </div>
        </div>
      </div>

      {error && (
        <div className="mt-4">
          <AlertBanner tone="error">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span>{error}</span>
              <Button variant="secondary" disabled={loading} onClick={() => void loadRecommendations()}>
                Retry matches
              </Button>
            </div>
          </AlertBanner>
        </div>
      )}

      {loading ? (
        <div
          role="status"
          aria-live="polite"
          aria-label="Loading AI matching recommendations"
          className="mt-4 grid gap-3"
        >
          <div className="h-24 animate-pulse rounded-r-sm bg-surface-subtle" />
          <div className="h-24 animate-pulse rounded-r-sm bg-surface-subtle" />
        </div>
      ) : unavailable ? null : items.length === 0 ? (
        <div className="mt-4 rounded-r-sm border border-border bg-surface-subtle p-4">
          <p className="text-sm text-text-secondary">
            {hasPrior
              ? "No additional job recommendations on this page."
              : "No eligible published jobs available for matching yet. Explore jobs in hybrid search or the public directory."}
          </p>
          <div className="mt-3 flex flex-wrap gap-2">
            <a
              href="#cand-search"
              className="inline-flex min-h-11 items-center rounded-r-sm border border-border-strong bg-surface px-3 text-sm font-medium text-violet-dark hover:bg-lavender"
            >
              Jump to hybrid job search
            </a>
            <Link
              to="/"
              className="inline-flex min-h-11 items-center rounded-r-sm border border-border-strong bg-surface px-3 text-sm font-medium text-violet-dark hover:bg-lavender"
            >
              Browse public job directory
            </Link>
          </div>
        </div>
      ) : (
        <ul className="mt-4 grid gap-3">
          {items.map((rec) => {
            const isSelected = selectedJobId === rec.job.jobId;
            const isBusyThis = explainingJobId === rec.job.jobId;
            return (
              <li
                key={rec.job.jobId}
                className={
                  "grid min-w-0 gap-3 rounded-r-sm border p-4 " +
                  (isSelected ? "border-violet-dark bg-surface-subtle" : "border-border bg-surface")
                }
              >
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div className="grid min-w-0 gap-1">
                    <Link
                      to={`/jobs/${encodeURIComponent(rec.job.jobId)}`}
                      className="break-words text-lg font-semibold text-violet-dark underline-offset-2 hover:underline"
                    >
                      {rec.job.title}
                    </Link>
                    <p className="text-sm text-text-secondary">
                      {rec.job.location} · <span className="font-mono text-xs">{rec.scoringVersion}</span>
                    </p>
                    <div className="mt-1 flex flex-wrap items-center gap-2">
                      <StatusBadge status={rec.fit.status} />
                      <StatusBadge status={rec.job.experienceBand} />
                      <StatusBadge status={rec.job.employmentType} />
                    </div>
                  </div>
                  <div className="flex flex-wrap items-center gap-3">
                    <div className="rounded-r-sm border border-border bg-surface px-3 py-2 text-right">
                      <span className="block text-xs text-text-secondary">Advisory fit</span>
                      <strong className="font-mono text-base text-text-primary">
                        {formatUnitScore(rec.fit)}
                      </strong>
                    </div>
                    <Button
                      variant={isSelected ? "secondary" : "primary"}
                      loading={isBusyThis}
                      disabled={explainingJobId !== null && !isBusyThis}
                      aria-expanded={isSelected}
                      aria-controls={isSelected ? "c6-explanation-panel" : undefined}
                      onClick={(event) =>
                        isSelected
                          ? closeExplanation()
                          : void inspectExplanation(rec.job.jobId, rec.job.title, event.currentTarget)
                      }
                    >
                      {isSelected ? "Hide fit breakdown" : "Inspect fit & skill gaps"}
                    </Button>
                  </div>
                </div>
                <p className="text-sm text-text-secondary">{rec.fit.reason}</p>
                {Array.isArray(rec.fit.evidence) && rec.fit.evidence.length > 0 && (
                  <ul className="flex flex-wrap gap-2">
                    {rec.fit.evidence.map((line, index) => (
                      <li
                        key={`${rec.job.jobId}-ev-${index}`}
                        className="rounded-r-sm border border-border bg-surface-subtle px-2 py-1 text-xs text-text-primary"
                      >
                        {line}
                      </li>
                    ))}
                  </ul>
                )}
              </li>
            );
          })}
        </ul>
      )}

      {selectedJobId && (
        <section
          id="c6-explanation-panel"
          aria-label="Explainable fit breakdown and skill gap analysis"
          aria-busy={explainingJobId !== null}
          className="mt-6 grid min-w-0 gap-4 rounded-r-md border-2 border-violet-dark bg-surface p-4"
        >
          <div className="flex flex-wrap items-start justify-between gap-3 border-b border-border pb-3">
            <div className="grid min-w-0 gap-1">
              <h3
                ref={explainHeadingRef}
                tabIndex={-1}
                className="break-words text-lg font-semibold text-text-primary"
              >
                Explainable fit breakdown{selectedJobTitle ? `: ${selectedJobTitle}` : ""}
              </h3>
              <p className="break-words text-xs text-text-secondary">
                Job ID: <span className="break-all font-mono">{selectedJobId}</span>
                {explanation ? (
                  <>
                    {" · "}Scoring version:{" "}
                    <span className="break-all font-mono">{explanation.scoringVersion}</span>
                  </>
                ) : null}
              </p>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <Button
                variant="secondary"
                disabled={explainingJobId !== null}
                onClick={() => void inspectExplanation(selectedJobId, selectedJobTitle)}
              >
                Reload explanation
              </Button>
              <Button variant="secondary" onClick={closeExplanation}>
                Close breakdown
              </Button>
            </div>
          </div>

          {explainingJobId !== null ? (
            <p role="status" aria-live="polite" className="text-sm text-text-secondary">
              Loading explainable score components and skill gaps…
            </p>
          ) : explainError ? (
            <AlertBanner tone="error">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span>{explainError}</span>
                <Button
                  variant="secondary"
                  onClick={() => void inspectExplanation(selectedJobId, selectedJobTitle)}
                >
                  Retry explanation
                </Button>
              </div>
            </AlertBanner>
          ) : explanation ? (
            <>
              <div className="grid min-w-0 gap-3 md:grid-cols-2">
                {COMPONENT_META.map(([key, title, weightNote]) => {
                  const comp = explanation.components[key];
                  const ev = Array.isArray(comp?.evidence) ? comp.evidence : [];
                  return (
                    <div
                      key={key}
                      className="grid min-w-0 gap-2 rounded-r-sm border border-border bg-surface-subtle p-3"
                    >
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <div className="min-w-0">
                          <h4 className="text-sm font-semibold text-text-primary">{title}</h4>
                          <span className="text-xs text-text-secondary">{weightNote}</span>
                        </div>
                        <StatusBadge status={comp.status} />
                      </div>
                      <p className="font-mono text-sm font-semibold text-text-primary">
                        Score: {formatUnitScore(comp)}
                      </p>
                      <p className="break-words text-sm text-text-secondary">{comp.reason}</p>
                      {ev.length > 0 && (
                        <ul className="grid min-w-0 gap-1 border-t border-border pt-2 text-xs text-text-primary">
                          {ev.map((item, idx) => (
                            <li key={`${key}-${idx}`} className="break-words">
                              • {item}
                            </li>
                          ))}
                        </ul>
                      )}
                    </div>
                  );
                })}
              </div>

              <div className="grid min-w-0 gap-3 border-t border-border pt-4">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <h4 className="text-base font-semibold text-text-primary">
                    Skill Gap Analysis ({explanation.gaps.length})
                  </h4>
                  <span className="text-xs text-text-secondary">
                    Unasserted skills remain Unknown — never assumed missing or scored as zero.
                  </span>
                </div>
                {explanation.gaps.length === 0 ? (
                  <p className="text-sm text-text-secondary">
                    This job lists no structured skill requirements.
                  </p>
                ) : (
                  <ul className="grid min-w-0 gap-3">
                    {explanation.gaps.map((gap) => (
                      <li
                        key={`${gap.canonicalSkillId}-${gap.taxonomyVersion}`}
                        className="grid min-w-0 gap-2 rounded-r-sm border border-border bg-surface-subtle p-3"
                      >
                        <div className="flex flex-wrap items-center justify-between gap-2">
                          <div className="flex flex-wrap items-center gap-2">
                            <StatusBadge status={gap.status} />
                            <span className="rounded-r-sm border border-border bg-surface px-2 py-0.5 font-mono text-xs text-text-secondary">
                              {gap.taxonomyVersion}
                            </span>
                          </div>
                          <span className="break-all font-mono text-xs text-text-secondary">
                            {gap.canonicalSkillId}
                          </span>
                        </div>
                        <p className="break-words text-sm text-text-primary">{gap.reason}</p>
                        {gap.status === "CONFIRMED_MISSING" && gap.learningDirection && (
                          <div className="break-words rounded-r-sm border border-warning-border bg-warning-soft px-3 py-2 text-sm text-warning-text">
                            <strong>Grounded practice direction:</strong> {gap.learningDirection}
                          </div>
                        )}
                      </li>
                    ))}
                  </ul>
                )}
              </div>
            </>
          ) : null}
        </section>
      )}
    </Card>
  );
}
