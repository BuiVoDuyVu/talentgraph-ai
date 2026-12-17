import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { AlertBanner } from "../../components/ui/AlertBanner";
import { Button } from "../../components/ui/Button";
import { Card } from "../../components/ui/Card";
import { StatusBadge } from "../../components/ui/StatusBadge";
import {
  ApiFailure,
  type EmploymentType,
  type ExperienceBand,
  type JobPublic,
  type Page,
  type SearchMode,
  type SearchResponse,
} from "../../lib/api";
import { useAuth } from "../auth/AuthProvider";

const MODES: [SearchMode, string][] = [
  ["HYBRID", "Hybrid RRF (default)"],
  ["SEMANTIC_ONLY", "Semantic only"],
  ["KEYWORD_ONLY", "Keyword only"],
];
const BANDS: ExperienceBand[] = ["ENTRY", "MID", "SENIOR"];
const TYPES: EmploymentType[] = ["INTERN", "FULL_TIME", "PART_TIME", "CONTRACT"];
const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

type CommittedJobFilters = {
  query: string;
  mode: SearchMode;
  experienceBand: string;
  employmentType: string;
  location: string;
  skills: string[];
};

function parseSkillUuids(raw: string): { skills: string[]; error: string | null } {
  const parts = raw
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean);
  if (parts.length > 20) {
    return { skills: [], error: "Enter at most 20 canonical skill UUIDs." };
  }
  for (const part of parts) {
    if (!UUID_PATTERN.test(part)) {
      return { skills: [], error: "Each skill filter must be a valid canonical UUID." };
    }
  }
  return { skills: parts, error: null };
}

export function CandidateJobSearchPanel({
  onInspectJob,
  onCorrelationId,
}: {
  onInspectJob?: (jobId: string, jobTitle: string, trigger: HTMLButtonElement | null) => void;
  onCorrelationId?: (cid: string | null) => void;
}) {
  const { authedFetchWithMeta } = useAuth();
  const [query, setQuery] = useState("");
  const [mode, setMode] = useState<SearchMode>("HYBRID");
  const [experienceBand, setExperienceBand] = useState("");
  const [employmentType, setEmploymentType] = useState("");
  const [location, setLocation] = useState("");
  const [skillsInput, setSkillsInput] = useState("");
  const [skillsError, setSkillsError] = useState("");

  const [committed, setCommitted] = useState<CommittedJobFilters | null>(null);
  const [result, setResult] = useState<SearchResponse<JobPublic> | null>(null);
  const [hasPrior, setHasPrior] = useState(false);
  const [loading, setLoading] = useState(false);
  const [unavailable, setUnavailable] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  const [savedIds, setSavedIds] = useState<Set<string>>(() => new Set());
  const [savingJobId, setSavingJobId] = useState<string | null>(null);

  const searchSeqRef = useRef(0);
  const savedSeqRef = useRef(0);
  const onCidRef = useRef(onCorrelationId);
  onCidRef.current = onCorrelationId;

  useEffect(() => {
    const seq = ++savedSeqRef.current;
    void (async () => {
      try {
        const { data } = await authedFetchWithMeta<Page<JobPublic>>("saved-jobs?limit=100", {
          method: "GET",
        });
        if (seq !== savedSeqRef.current) return;
        const ids = new Set((Array.isArray(data?.items) ? data.items : []).map((item) => item.jobId));
        setSavedIds(ids);
      } catch {
        // Non-blocking hydration; save toggles remain operational.
      }
    })();
    return () => {
      searchSeqRef.current++;
      savedSeqRef.current++;
    };
  }, [authedFetchWithMeta]);

  const executeSearch = useCallback(
    async (filters: CommittedJobFilters, cursor?: string) => {
      const seq = ++searchSeqRef.current;
      setLoading(true);
      setError("");
      setUnavailable(false);
      setNotice("");
      try {
        const qs = new URLSearchParams({ limit: "20", mode: filters.mode });
        if (filters.query) qs.set("query", filters.query);
        if (filters.experienceBand) qs.set("experienceBand", filters.experienceBand);
        if (filters.employmentType) qs.set("employmentType", filters.employmentType);
        if (filters.location) qs.set("location", filters.location);
        for (const id of filters.skills) qs.append("skills", id);
        if (cursor) qs.set("cursor", cursor);

        const { data, correlationId } = await authedFetchWithMeta<SearchResponse<JobPublic>>(
          `search/jobs?${qs.toString()}`,
          { method: "GET" },
        );
        if (seq !== searchSeqRef.current) return;
        if (correlationId) onCidRef.current?.(correlationId);
        setCommitted(filters);
        setResult({
          ...data,
          items: Array.isArray(data?.items) ? data.items : [],
        });
        setHasPrior(Boolean(cursor));
      } catch (failure) {
        if (seq !== searchSeqRef.current) return;
        const res = failure instanceof ApiFailure ? failure : null;
        if (res?.correlationId) onCidRef.current?.(res.correlationId);
        if (res?.status === 400 && res.detail?.errorCode === "INVALID_CURSOR") {
          setCommitted(filters);
          setResult(null);
          setHasPrior(false);
          setError("That search page cursor is no longer valid. Run the search again from page 1.");
        } else if (res?.status === 503) {
          setCommitted(filters);
          setUnavailable(true);
          setResult(null);
          setHasPrior(false);
          setError("Job search is temporarily unavailable. Your filters are preserved — retry shortly.");
        } else if (res?.status === 422) {
          setUnavailable(false);
          setResult(null);
          setHasPrior(false);
          setError("Check your search filters and try again.");
        } else {
          setCommitted(filters);
          setUnavailable(true);
          setResult(null);
          setHasPrior(false);
          setError("Could not execute job search. Try again.");
        }
      } finally {
        if (seq === searchSeqRef.current) setLoading(false);
      }
    },
    [authedFetchWithMeta],
  );

  function handleSubmit(event: FormEvent) {
    event.preventDefault();
    const parsedSkills = parseSkillUuids(skillsInput);
    if (parsedSkills.error) {
      setSkillsError(parsedSkills.error);
      return;
    }
    setSkillsError("");
    const filters: CommittedJobFilters = {
      query: query.trim(),
      mode,
      experienceBand,
      employmentType,
      location: location.trim(),
      skills: parsedSkills.skills,
    };
    void executeSearch(filters);
  }

  function clearFilters() {
    searchSeqRef.current++;
    setQuery("");
    setMode("HYBRID");
    setExperienceBand("");
    setEmploymentType("");
    setLocation("");
    setSkillsInput("");
    setSkillsError("");
    setCommitted(null);
    setResult(null);
    setHasPrior(false);
    setUnavailable(false);
    setError("");
    setNotice("");
    setLoading(false);
  }

  async function toggleSaved(job: JobPublic) {
    if (savingJobId !== null) return;
    const seq = ++savedSeqRef.current;
    const isSaved = savedIds.has(job.jobId);
    setSavingJobId(job.jobId);
    setNotice("");
    setError("");
    try {
      const { correlationId } = await authedFetchWithMeta<void>(
        `saved-jobs/${encodeURIComponent(job.jobId)}`,
        { method: isSaved ? "DELETE" : "PUT" },
      );
      if (seq !== savedSeqRef.current) return;
      if (correlationId) onCidRef.current?.(correlationId);
      setSavedIds((prev) => {
        const next = new Set(prev);
        if (isSaved) next.delete(job.jobId);
        else next.add(job.jobId);
        return next;
      });
      setNotice(isSaved ? `Removed ${job.title} from saved jobs.` : `Saved ${job.title}.`);
    } catch (failure) {
      if (seq !== savedSeqRef.current) return;
      const res = failure instanceof ApiFailure ? failure : null;
      if (res?.correlationId) onCidRef.current?.(res.correlationId);
      setError(
        res?.status === 404
          ? "That job is no longer visible and cannot be saved."
          : "Could not update saved job state. Try again.",
      );
    } finally {
      if (seq === savedSeqRef.current) setSavingJobId(null);
    }
  }

  const nextCursor = result?.page?.nextCursor ?? null;

  return (
    <Card id="cand-search" aria-busy={loading}>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2>Hybrid job search</h2>
          <p className="mt-1 text-sm text-text-secondary">
            Search published synthetic jobs using Hybrid RRF, Semantic vector cosine, or Keyword full-text
            retrieval.
          </p>
        </div>
        {result && (
          <div className="flex min-w-0 flex-wrap items-center gap-2">
            <StatusBadge status={result.retrievalMode} />
            <span className="break-all rounded-r-sm border border-border bg-surface-subtle px-2 py-1 font-mono text-xs text-text-secondary">
              {result.scoringVersion}
            </span>
            {result.modelVersion && (
              <span className="break-all rounded-r-sm border border-border bg-surface-subtle px-2 py-1 font-mono text-xs text-text-secondary">
                {result.modelVersion}
              </span>
            )}
          </div>
        )}
      </div>

      <form
        onSubmit={handleSubmit}
        noValidate
        className="mt-4 grid min-w-0 gap-3 border-b border-border pb-4"
      >
        <div className="grid min-w-0 gap-3 md:grid-cols-2">
          <div className="grid min-w-0 gap-1">
            <label htmlFor="c5-query" className="text-sm font-medium">
              Search query
            </label>
            <input
              id="c5-query"
              className="w-full min-w-0 rounded-r-sm border border-border-strong p-3"
              placeholder="e.g. Java Spring Boot PostgreSQL backend"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
            />
          </div>
          <div className="grid min-w-0 gap-1">
            <label htmlFor="c5-mode" className="text-sm font-medium">
              Retrieval mode
            </label>
            <select
              id="c5-mode"
              className="w-full min-w-0 rounded-r-sm border border-border-strong p-3"
              value={mode}
              onChange={(e) => setMode(e.target.value as SearchMode)}
            >
              {MODES.map(([val, label]) => (
                <option key={val} value={val}>
                  {label}
                </option>
              ))}
            </select>
          </div>
        </div>
        <div className="grid min-w-0 gap-3 md:grid-cols-3">
          <div className="grid min-w-0 gap-1">
            <label htmlFor="c5-band" className="text-sm font-medium">
              Experience band
            </label>
            <select
              id="c5-band"
              className="w-full min-w-0 rounded-r-sm border border-border-strong p-3"
              value={experienceBand}
              onChange={(e) => setExperienceBand(e.target.value)}
            >
              <option value="">Any band</option>
              {BANDS.map((b) => (
                <option key={b} value={b}>
                  {b}
                </option>
              ))}
            </select>
          </div>
          <div className="grid min-w-0 gap-1">
            <label htmlFor="c5-type" className="text-sm font-medium">
              Employment type
            </label>
            <select
              id="c5-type"
              className="w-full min-w-0 rounded-r-sm border border-border-strong p-3"
              value={employmentType}
              onChange={(e) => setEmploymentType(e.target.value)}
            >
              <option value="">Any employment type</option>
              {TYPES.map((t) => (
                <option key={t} value={t}>
                  {t}
                </option>
              ))}
            </select>
          </div>
          <div className="grid min-w-0 gap-1">
            <label htmlFor="c5-location" className="text-sm font-medium">
              Location
            </label>
            <input
              id="c5-location"
              className="w-full min-w-0 rounded-r-sm border border-border-strong p-3"
              placeholder="e.g. Da Nang, Remote"
              value={location}
              onChange={(e) => setLocation(e.target.value)}
            />
          </div>
        </div>
        <div className="grid min-w-0 gap-1">
          <label htmlFor="c5-skills" className="text-sm font-medium">
            Required canonical skill UUIDs (optional, comma-separated)
          </label>
          <input
            id="c5-skills"
            aria-invalid={Boolean(skillsError)}
            aria-describedby={skillsError ? "err-c5-skills" : undefined}
            className="w-full min-w-0 rounded-r-sm border border-border-strong p-3 font-mono text-sm"
            placeholder="00000000-0000-0000-0000-000000000001"
            value={skillsInput}
            onChange={(e) => {
              setSkillsInput(e.target.value);
              setSkillsError("");
            }}
          />
          {skillsError && (
            <p id="err-c5-skills" className="text-sm text-error-text">
              {skillsError}
            </p>
          )}
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <Button type="submit" loading={loading}>
            Search jobs
          </Button>
          <Button type="button" variant="secondary" disabled={loading} onClick={clearFilters}>
            Clear filters
          </Button>
        </div>
      </form>

      {notice && (
        <div className="mt-4">
          <AlertBanner tone="success">{notice}</AlertBanner>
        </div>
      )}

      {result && (result.degraded || result.retrievalMode === "KEYWORD_FALLBACK") && (
        <div className="mt-4">
          <AlertBanner tone="warning">
            Keyword fallback active ({result.retrievalMode}):{" "}
            {result.degradedReason ??
              "Semantic retrieval is temporarily unavailable; serving authorized keyword matches."}
          </AlertBanner>
        </div>
      )}

      {error && (
        <div className="mt-4">
          <AlertBanner tone="error">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span>{error}</span>
              {unavailable && committed && (
                <Button variant="secondary" disabled={loading} onClick={() => void executeSearch(committed)}>
                  Retry search
                </Button>
              )}
            </div>
          </AlertBanner>
        </div>
      )}

      {loading ? (
        <div
          role="status"
          aria-live="polite"
          aria-label="Searching eligible synthetic jobs"
          className="mt-4 grid gap-3"
        >
          <div className="h-20 animate-pulse rounded-r-sm bg-surface-subtle" />
          <div className="h-20 animate-pulse rounded-r-sm bg-surface-subtle" />
        </div>
      ) : unavailable ? null : !result ? (
        <p className="mt-4 text-sm text-text-secondary">
          Choose filters and select <strong>Search jobs</strong> to run authenticated hybrid, semantic, or
          keyword retrieval.
        </p>
      ) : result.items.length === 0 ? (
        <div className="mt-4 rounded-r-sm border border-border bg-surface-subtle p-4">
          <p className="text-sm text-text-secondary">
            {hasPrior
              ? "No additional jobs on this page."
              : "No eligible published jobs matched your current filters. Adjust your query or clear filters."}
          </p>
        </div>
      ) : (
        <div className="mt-4 grid gap-3">
          <ul className="grid gap-3">
            {result.items.map((job) => {
              const isSaved = savedIds.has(job.jobId);
              const isSavingThis = savingJobId === job.jobId;
              return (
                <li
                  key={job.jobId}
                  className="grid min-w-0 gap-2 rounded-r-sm border border-border bg-surface p-4"
                >
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div className="grid min-w-0 gap-1">
                      <Link
                        to={`/jobs/${encodeURIComponent(job.jobId)}`}
                        className="break-words text-base font-semibold text-violet-dark underline-offset-2 hover:underline"
                      >
                        {job.title}
                      </Link>
                      <p className="text-sm text-text-secondary">{job.location}</p>
                      <div className="flex flex-wrap items-center gap-2">
                        <StatusBadge status={job.experienceBand} />
                        <StatusBadge status={job.employmentType} />
                      </div>
                    </div>
                    <div className="flex flex-wrap items-center gap-2">
                      {onInspectJob && (
                        <Button
                          variant="primary"
                          onClick={(event) => onInspectJob(job.jobId, job.title, event.currentTarget)}
                          aria-label={`Inspect fit for ${job.title}`}
                        >
                          Inspect fit
                        </Button>
                      )}
                      <Button
                        variant="secondary"
                        loading={isSavingThis}
                        disabled={savingJobId !== null && !isSavingThis}
                        aria-label={isSaved ? `Remove saved ${job.title}` : `Save ${job.title}`}
                        onClick={() => void toggleSaved(job)}
                      >
                        {isSaved ? "Saved (Remove)" : "Save job"}
                      </Button>
                    </div>
                  </div>
                  <p className="text-sm text-text-secondary">{job.requirementsText}</p>
                </li>
              );
            })}
          </ul>
          {(hasPrior || nextCursor) && committed && (
            <div className="flex flex-wrap items-center gap-2 pt-2">
              {hasPrior && (
                <Button variant="secondary" disabled={loading} onClick={() => void executeSearch(committed)}>
                  First search page
                </Button>
              )}
              {nextCursor && (
                <Button
                  variant="secondary"
                  disabled={loading}
                  onClick={() => void executeSearch(committed, nextCursor)}
                >
                  Next search page
                </Button>
              )}
            </div>
          )}
        </div>
      )}
    </Card>
  );
}
