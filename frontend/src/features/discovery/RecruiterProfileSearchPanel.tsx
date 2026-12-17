import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { AlertBanner } from "../../components/ui/AlertBanner";
import { Button } from "../../components/ui/Button";
import { Card } from "../../components/ui/Card";
import { StatusBadge } from "../../components/ui/StatusBadge";
import {
  ApiFailure,
  type ExperienceBand,
  type ProfileProjection,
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
const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

type CommittedProfileFilters = {
  query: string;
  mode: SearchMode;
  experienceBand: string;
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

export function RecruiterProfileSearchPanel({
  companyId,
  onShortlisted,
  onCorrelationId,
}: {
  companyId: string;
  onShortlisted?: () => void;
  onCorrelationId?: (cid: string | null) => void;
}) {
  const { authedFetchWithMeta } = useAuth();
  const [query, setQuery] = useState("");
  const [mode, setMode] = useState<SearchMode>("HYBRID");
  const [experienceBand, setExperienceBand] = useState("");
  const [location, setLocation] = useState("");
  const [skillsInput, setSkillsInput] = useState("");
  const [skillsError, setSkillsError] = useState("");

  const [committed, setCommitted] = useState<CommittedProfileFilters | null>(null);
  const [result, setResult] = useState<SearchResponse<ProfileProjection> | null>(null);
  const [hasPrior, setHasPrior] = useState(false);
  const [loading, setLoading] = useState(false);
  const [unavailable, setUnavailable] = useState(false);

  const [inspectingId, setInspectingId] = useState<string | null>(null);
  const [inspected, setInspected] = useState<ProfileProjection | null>(null);
  const [shortlistingId, setShortlistingId] = useState<string | null>(null);

  const [notice, setNotice] = useState("");
  const [error, setError] = useState("");

  const searchSeqRef = useRef(0);
  const inspectSeqRef = useRef(0);
  const shortlistSeqRef = useRef(0);
  const onCidRef = useRef(onCorrelationId);
  onCidRef.current = onCorrelationId;

  useEffect(() => {
    searchSeqRef.current++;
    inspectSeqRef.current++;
    shortlistSeqRef.current++;
    setCommitted(null);
    setResult(null);
    setHasPrior(false);
    setLoading(false);
    setUnavailable(false);
    setInspectingId(null);
    setInspected(null);
    setShortlistingId(null);
    setNotice("");
    setError("");
    setSkillsError("");
    return () => {
      searchSeqRef.current++;
      inspectSeqRef.current++;
      shortlistSeqRef.current++;
    };
  }, [companyId]);

  const executeSearch = useCallback(
    async (filters: CommittedProfileFilters, cursor?: string) => {
      const seq = ++searchSeqRef.current;
      inspectSeqRef.current++;
      setInspected(null);
      setInspectingId(null);
      setLoading(true);
      setError("");
      setUnavailable(false);
      setNotice("");
      try {
        const qs = new URLSearchParams({ limit: "20", mode: filters.mode });
        if (filters.query) qs.set("query", filters.query);
        if (filters.experienceBand) qs.set("experienceBand", filters.experienceBand);
        if (filters.location) qs.set("location", filters.location);
        for (const id of filters.skills) qs.append("skills", id);
        if (cursor) qs.set("cursor", cursor);

        const { data, correlationId } = await authedFetchWithMeta<SearchResponse<ProfileProjection>>(
          `companies/${encodeURIComponent(companyId)}/search/profiles?${qs.toString()}`,
          { method: "GET" },
        );
        if (seq !== searchSeqRef.current) return;
        if (correlationId) onCidRef.current?.(correlationId);
        setCommitted(filters);
        setResult({
          ...data,
          items: Array.isArray(data?.items)
            ? data.items.map((item) => ({
                ...item,
                skills: Array.isArray(item.skills) ? item.skills : [],
              }))
            : [],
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
          setError("That profile search cursor is no longer valid. Run the search again from page 1.");
        } else if (res?.status === 503) {
          setCommitted(filters);
          setUnavailable(true);
          setResult(null);
          setHasPrior(false);
          setError("Eligible profile search is temporarily unavailable. Retry shortly.");
        } else if (res?.status === 422) {
          setUnavailable(false);
          setResult(null);
          setHasPrior(false);
          setError("Check your profile search filters and try again.");
        } else {
          setCommitted(filters);
          setUnavailable(true);
          setResult(null);
          setHasPrior(false);
          setError("Could not search eligible synthetic profiles. Try again.");
        }
      } finally {
        if (seq === searchSeqRef.current) setLoading(false);
      }
    },
    [authedFetchWithMeta, companyId],
  );

  function handleSubmit(event: FormEvent) {
    event.preventDefault();
    const parsedSkills = parseSkillUuids(skillsInput);
    if (parsedSkills.error) {
      setSkillsError(parsedSkills.error);
      return;
    }
    setSkillsError("");
    const filters: CommittedProfileFilters = {
      query: query.trim(),
      mode,
      experienceBand,
      location: location.trim(),
      skills: parsedSkills.skills,
    };
    void executeSearch(filters);
  }

  function clearFilters() {
    searchSeqRef.current++;
    inspectSeqRef.current++;
    setQuery("");
    setMode("HYBRID");
    setExperienceBand("");
    setLocation("");
    setSkillsInput("");
    setSkillsError("");
    setCommitted(null);
    setResult(null);
    setHasPrior(false);
    setUnavailable(false);
    setInspected(null);
    setInspectingId(null);
    setError("");
    setNotice("");
    setLoading(false);
  }

  async function inspectLiveProjection(profileId: string) {
    if (inspectingId !== null) return;
    const seq = ++inspectSeqRef.current;
    setInspectingId(profileId);
    setError("");
    setNotice("");
    try {
      const { data, correlationId } = await authedFetchWithMeta<ProfileProjection>(
        `companies/${encodeURIComponent(companyId)}/profiles/${encodeURIComponent(profileId)}`,
        { method: "GET" },
      );
      if (seq !== inspectSeqRef.current) return;
      if (correlationId) onCidRef.current?.(correlationId);
      setInspected({ ...data, skills: Array.isArray(data?.skills) ? data.skills : [] });
    } catch (failure) {
      if (seq !== inspectSeqRef.current) return;
      const res = failure instanceof ApiFailure ? failure : null;
      if (res?.correlationId) onCidRef.current?.(res.correlationId);
      if (res?.status === 404) {
        setInspected((prev) => (prev?.profileId === profileId ? null : prev));
        setResult((prev) =>
          prev ? { ...prev, items: prev.items.filter((item) => item.profileId !== profileId) } : prev,
        );
        setError(
          "This synthetic profile is no longer opted in or eligible for discovery. Cached detail has been removed.",
        );
      } else {
        setError("Could not inspect live synthetic profile projection.");
      }
    } finally {
      if (seq === inspectSeqRef.current) setInspectingId(null);
    }
  }

  async function addManualShortlist(profileId: string) {
    if (shortlistingId !== null) return;
    const seq = ++shortlistSeqRef.current;
    setShortlistingId(profileId);
    setError("");
    setNotice("");
    try {
      const { correlationId } = await authedFetchWithMeta<void>(
        `companies/${encodeURIComponent(companyId)}/shortlist/${encodeURIComponent(profileId)}`,
        { method: "PUT" },
      );
      if (seq !== shortlistSeqRef.current) return;
      if (correlationId) onCidRef.current?.(correlationId);
      setNotice("Eligible synthetic profile added to manual company shortlist.");
      onShortlisted?.();
    } catch (failure) {
      if (seq !== shortlistSeqRef.current) return;
      const res = failure instanceof ApiFailure ? failure : null;
      if (res?.correlationId) onCidRef.current?.(res.correlationId);
      if (res?.status === 404) {
        setInspected((prev) => (prev?.profileId === profileId ? null : prev));
        setResult((prev) =>
          prev ? { ...prev, items: prev.items.filter((item) => item.profileId !== profileId) } : prev,
        );
        setError("Profile is no longer eligible for synthetic discovery and cannot be shortlisted.");
      } else {
        setError("Could not add profile to company shortlist.");
      }
    } finally {
      if (seq === shortlistSeqRef.current) setShortlistingId(null);
    }
  }

  const nextCursor = result?.page?.nextCursor ?? null;

  return (
    <Card id="rec-profile-search" aria-busy={loading || inspectingId !== null}>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2>Eligible synthetic profile search (R3)</h2>
          <p className="mt-1 text-sm text-text-secondary">
            Search verified opted-in synthetic candidate projections only. Private profiles, raw CVs, and
            contact identifiers are never exposed.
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
            <label htmlFor="r3-query" className="text-sm font-medium">
              Search query
            </label>
            <input
              id="r3-query"
              className="w-full min-w-0 rounded-r-sm border border-border-strong p-3"
              placeholder="e.g. Spring Boot REST API PostgreSQL"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
            />
          </div>
          <div className="grid min-w-0 gap-1">
            <label htmlFor="r3-mode" className="text-sm font-medium">
              Retrieval mode
            </label>
            <select
              id="r3-mode"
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
        <div className="grid min-w-0 gap-3 md:grid-cols-2">
          <div className="grid min-w-0 gap-1">
            <label htmlFor="r3-band" className="text-sm font-medium">
              Experience band
            </label>
            <select
              id="r3-band"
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
            <label htmlFor="r3-location" className="text-sm font-medium">
              Location
            </label>
            <input
              id="r3-location"
              className="w-full min-w-0 rounded-r-sm border border-border-strong p-3"
              placeholder="e.g. Ho Chi Minh City"
              value={location}
              onChange={(e) => setLocation(e.target.value)}
            />
          </div>
        </div>
        <div className="grid min-w-0 gap-1">
          <label htmlFor="r3-skills" className="text-sm font-medium">
            Required canonical skill UUIDs (optional, comma-separated)
          </label>
          <input
            id="r3-skills"
            aria-invalid={Boolean(skillsError)}
            aria-describedby={skillsError ? "err-r3-skills" : undefined}
            className="w-full min-w-0 rounded-r-sm border border-border-strong p-3 font-mono text-sm"
            placeholder="00000000-0000-0000-0000-000000000001"
            value={skillsInput}
            onChange={(e) => {
              setSkillsInput(e.target.value);
              setSkillsError("");
            }}
          />
          {skillsError && (
            <p id="err-r3-skills" className="text-sm text-error-text">
              {skillsError}
            </p>
          )}
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <Button type="submit" loading={loading}>
            Search eligible profiles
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
                  Retry profile search
                </Button>
              )}
            </div>
          </AlertBanner>
        </div>
      )}

      {inspected && (
        <div className="mt-4 grid gap-2 rounded-r-sm border border-violet-dark bg-surface-subtle p-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h3 className="font-semibold">{inspected.headline}</h3>
              <p className="text-xs text-text-secondary">
                {inspected.location ?? "Location unspecified"}
                {inspected.experienceBand ? ` · ${inspected.experienceBand}` : ""}
              </p>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <Button
                variant="primary"
                loading={shortlistingId === inspected.profileId}
                disabled={shortlistingId !== null}
                onClick={() => void addManualShortlist(inspected.profileId)}
              >
                Shortlist profile
              </Button>
              <Button variant="secondary" onClick={() => setInspected(null)}>
                Close detail
              </Button>
            </div>
          </div>
          {inspected.skills.length > 0 ? (
            <ul className="flex flex-wrap gap-2">
              {inspected.skills.map((s) => (
                <li
                  key={`${s.canonicalSkillId}-${s.taxonomyVersion}`}
                  className="rounded-r-sm border border-border bg-surface px-2 py-1 text-xs"
                >
                  {s.value} <span className="text-text-secondary">({s.taxonomyVersion})</span>
                </li>
              ))}
            </ul>
          ) : (
            <p className="text-xs text-text-secondary">No owner-confirmed supported skills listed.</p>
          )}
        </div>
      )}

      {loading ? (
        <div
          role="status"
          aria-live="polite"
          aria-label="Searching eligible synthetic profiles"
          className="mt-4 grid gap-3"
        >
          <div className="h-20 animate-pulse rounded-r-sm bg-surface-subtle" />
        </div>
      ) : unavailable ? null : !result ? (
        <p className="mt-4 text-sm text-text-secondary">
          Select <strong>Search eligible profiles</strong> to find verified opted-in synthetic projections.
        </p>
      ) : result.items.length === 0 ? (
        <div className="mt-4 rounded-r-sm border border-border bg-surface-subtle p-4">
          <p className="text-sm text-text-secondary">
            {hasPrior
              ? "No additional eligible profiles on this page."
              : "No opted-in synthetic profiles matched your current filters."}
          </p>
        </div>
      ) : (
        <div className="mt-4 grid gap-3">
          <ul className="grid gap-3">
            {result.items.map((proj) => {
              const shortId = proj.profileId.slice(0, 8);
              return (
                <li
                  key={proj.profileId}
                  className="grid min-w-0 gap-2 rounded-r-sm border border-border bg-surface p-4"
                >
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="min-w-0">
                      <span className="break-words font-semibold text-text-primary">{proj.headline}</span>
                      <p className="text-xs text-text-secondary">
                        {proj.location ?? "Location unspecified"}
                        {proj.experienceBand ? ` · ${proj.experienceBand}` : ""}
                      </p>
                    </div>
                    <div className="flex flex-wrap items-center gap-2">
                      {proj.experienceBand && <StatusBadge status={proj.experienceBand} />}
                      <Button
                        variant="secondary"
                        loading={inspectingId === proj.profileId}
                        disabled={inspectingId !== null}
                        aria-label={`Inspect search result ${proj.headline} (${shortId})`}
                        onClick={() => void inspectLiveProjection(proj.profileId)}
                      >
                        Inspect live
                      </Button>
                      <Button
                        variant="primary"
                        loading={shortlistingId === proj.profileId}
                        disabled={shortlistingId !== null}
                        aria-label={`Add ${proj.headline} (${shortId}) to manual shortlist`}
                        onClick={() => void addManualShortlist(proj.profileId)}
                      >
                        Add to shortlist
                      </Button>
                    </div>
                  </div>
                  {proj.skills.length > 0 && (
                    <ul className="flex flex-wrap gap-2">
                      {proj.skills.map((s) => (
                        <li
                          key={`${s.canonicalSkillId}-${s.taxonomyVersion}`}
                          className="rounded-r-sm border border-border bg-surface-subtle px-2 py-1 text-xs"
                        >
                          {s.value} <span className="text-text-secondary">({s.taxonomyVersion})</span>
                        </li>
                      ))}
                    </ul>
                  )}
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
