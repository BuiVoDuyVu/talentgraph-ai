import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { AlertBanner } from "../../components/ui/AlertBanner";
import { Button } from "../../components/ui/Button";
import { Card } from "../../components/ui/Card";
import { StatusBadge } from "../../components/ui/StatusBadge";
import { ApiFailure, type Page, type ProfileProjection } from "../../lib/api";
import { useAuth } from "../auth/AuthProvider";

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

type BusyShortlistAction = {
  profileId: string;
  kind: "add" | "remove";
};

export function RecruiterShortlistPanel({
  companyId,
  refreshToken = 0,
  onCorrelationId,
}: {
  companyId: string;
  refreshToken?: number;
  onCorrelationId?: (cid: string | null) => void;
}) {
  const { authedFetchWithMeta } = useAuth();
  const [items, setItems] = useState<ProfileProjection[]>([]);
  const [cursor, setCursor] = useState<string | null>(null);
  const [hasPrior, setHasPrior] = useState(false);
  const [loading, setLoading] = useState(true);
  const [busyAction, setBusyAction] = useState<BusyShortlistAction | null>(null);

  const [lookupId, setLookupId] = useState("");
  const [lookupFieldError, setLookupFieldError] = useState("");
  const [inspecting, setInspecting] = useState(false);
  const [inspected, setInspected] = useState<ProfileProjection | null>(null);

  const [notice, setNotice] = useState("");
  const [error, setError] = useState("");

  const listSeqRef = useRef(0);
  const inspectSeqRef = useRef(0);
  const mutationSeqRef = useRef(0);
  const lastRefreshRef = useRef(refreshToken);
  const onCidRef = useRef(onCorrelationId);
  onCidRef.current = onCorrelationId;

  const loadShortlist = useCallback(
    async (nextCursor?: string, clearNotice = true) => {
      const seq = ++listSeqRef.current;
      setLoading(true);
      setError("");
      if (clearNotice) setNotice("");
      try {
        const qs = new URLSearchParams({ limit: "20" });
        if (nextCursor) qs.set("cursor", nextCursor);
        const { data: page, correlationId: cid } = await authedFetchWithMeta<Page<ProfileProjection>>(
          `companies/${encodeURIComponent(companyId)}/shortlist?${qs.toString()}`,
          { method: "GET" },
        );
        if (seq !== listSeqRef.current) return;
        if (cid) onCidRef.current?.(cid);
        setItems(Array.isArray(page?.items) ? page.items : []);
        setCursor(page?.page?.nextCursor ?? null);
        setHasPrior(Boolean(nextCursor));
      } catch (failure) {
        if (seq !== listSeqRef.current) return;
        const res = failure instanceof ApiFailure ? failure : null;
        if (res?.correlationId) onCidRef.current?.(res.correlationId);
        if (res?.status === 400 && res.detail?.errorCode === "INVALID_CURSOR") {
          setCursor(null);
          setHasPrior(false);
          setError("That shortlist page cursor is no longer valid. Reload from the first page.");
        } else {
          setError("Could not load company shortlist.");
        }
      } finally {
        if (seq === listSeqRef.current) setLoading(false);
      }
    },
    [authedFetchWithMeta, companyId],
  );

  useEffect(() => {
    inspectSeqRef.current++;
    mutationSeqRef.current++;
    setItems([]);
    setCursor(null);
    setHasPrior(false);
    setLookupId("");
    setLookupFieldError("");
    setInspecting(false);
    setInspected(null);
    setNotice("");
    setError("");
    setBusyAction(null);
    void loadShortlist(undefined, true);
    return () => {
      listSeqRef.current++;
      inspectSeqRef.current++;
      mutationSeqRef.current++;
    };
  }, [companyId, loadShortlist]);

  useEffect(() => {
    if (refreshToken !== lastRefreshRef.current) {
      lastRefreshRef.current = refreshToken;
      void loadShortlist(undefined, false);
    }
  }, [refreshToken, loadShortlist]);

  async function inspectProfile(profileId: string) {
    if (inspecting || busyAction !== null) return;
    const seq = ++inspectSeqRef.current;
    setInspecting(true);
    setError("");
    setNotice("");
    setLookupFieldError("");
    try {
      const { data: proj, correlationId: cid } = await authedFetchWithMeta<ProfileProjection>(
        `companies/${encodeURIComponent(companyId)}/profiles/${encodeURIComponent(profileId)}`,
        { method: "GET" },
      );
      if (seq !== inspectSeqRef.current) return;
      if (cid) onCidRef.current?.(cid);
      if (proj && typeof proj.profileId === "string" && typeof proj.headline === "string") {
        setInspected({ ...proj, skills: Array.isArray(proj.skills) ? proj.skills : [] });
      } else {
        setInspected(null);
        setError("Received an unexpected profile projection response.");
      }
    } catch (failure) {
      if (seq !== inspectSeqRef.current) return;
      const res = failure instanceof ApiFailure ? failure : null;
      if (res?.correlationId) onCidRef.current?.(res.correlationId);
      setInspected(null);
      setError(
        res?.status === 404
          ? "Profile not found or not eligible for synthetic discovery."
          : "Could not inspect synthetic profile.",
      );
    } finally {
      if (seq === inspectSeqRef.current) setInspecting(false);
    }
  }

  async function handleInspectSubmit(event: FormEvent) {
    event.preventDefault();
    const trimmed = lookupId.trim();
    if (!UUID_PATTERN.test(trimmed)) {
      setLookupFieldError("Enter a valid synthetic profile UUID.");
      return;
    }
    await inspectProfile(trimmed);
  }

  async function addShortlist(profileId: string) {
    if (busyAction !== null || loading || inspecting) return;
    const lSeq = ++listSeqRef.current;
    const mSeq = ++mutationSeqRef.current;
    setBusyAction({ profileId, kind: "add" });
    setError("");
    setNotice("");
    try {
      const { correlationId: cid } = await authedFetchWithMeta<void>(
        `companies/${encodeURIComponent(companyId)}/shortlist/${encodeURIComponent(profileId)}`,
        { method: "PUT" },
      );
      if (lSeq !== listSeqRef.current || mSeq !== mutationSeqRef.current) return;
      if (cid) onCidRef.current?.(cid);
      setNotice("Eligible synthetic profile added to manual shortlist.");
      await loadShortlist(undefined, false);
    } catch (failure) {
      if (lSeq !== listSeqRef.current || mSeq !== mutationSeqRef.current) return;
      const res = failure instanceof ApiFailure ? failure : null;
      if (res?.correlationId) onCidRef.current?.(res.correlationId);
      if (res?.status === 404) {
        setInspected((prev) => (prev?.profileId === profileId ? null : prev));
        setError("Profile is not eligible for synthetic discovery and cannot be shortlisted.");
      } else {
        setError("Could not add profile to shortlist.");
      }
    } finally {
      if (mSeq === mutationSeqRef.current) setBusyAction(null);
    }
  }

  async function removeShortlist(profileId: string) {
    if (busyAction !== null || loading) return;
    const lSeq = ++listSeqRef.current;
    const mSeq = ++mutationSeqRef.current;
    setBusyAction({ profileId, kind: "remove" });
    setError("");
    setNotice("");
    try {
      const { correlationId: cid } = await authedFetchWithMeta<void>(
        `companies/${encodeURIComponent(companyId)}/shortlist/${encodeURIComponent(profileId)}`,
        { method: "DELETE" },
      );
      if (lSeq !== listSeqRef.current || mSeq !== mutationSeqRef.current) return;
      if (cid) onCidRef.current?.(cid);
      setItems((prev) => prev.filter((p) => p.profileId !== profileId));
      setNotice("Profile removed from company shortlist.");
    } catch (failure) {
      if (lSeq !== listSeqRef.current || mSeq !== mutationSeqRef.current) return;
      const res = failure instanceof ApiFailure ? failure : null;
      if (res?.correlationId) onCidRef.current?.(res.correlationId);
      setError("Could not remove profile from shortlist.");
    } finally {
      if (mSeq === mutationSeqRef.current) setBusyAction(null);
    }
  }

  return (
    <Card id="rec-shortlist" aria-busy={loading || inspecting}>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2>Manual shortlist &amp; eligible discovery</h2>
          <p className="mt-1 text-xs text-text-secondary">
            Shortlisting is manual, company-scoped, and independent of application stages. Only verified
            opted-in synthetic profiles appear.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <Button
            variant="secondary"
            disabled={loading || busyAction !== null}
            onClick={() => void loadShortlist(undefined, true)}
          >
            Refresh shortlist
          </Button>
          {hasPrior && (
            <Button
              variant="secondary"
              disabled={loading || busyAction !== null}
              onClick={() => void loadShortlist(undefined, true)}
            >
              First shortlist page
            </Button>
          )}
          {cursor && (
            <Button
              variant="secondary"
              disabled={loading || busyAction !== null}
              onClick={() => void loadShortlist(cursor, true)}
            >
              Next shortlist page
            </Button>
          )}
        </div>
      </div>

      {notice && (
        <div className="mt-3">
          <AlertBanner tone="success">{notice}</AlertBanner>
        </div>
      )}
      {error && (
        <div className="mt-3">
          <AlertBanner tone="error">{error}</AlertBanner>
        </div>
      )}

      <form
        onSubmit={handleInspectSubmit}
        noValidate
        className="mt-4 grid max-w-xl gap-2 border-b border-border pb-4"
        aria-busy={inspecting}
      >
        <label htmlFor="shortlist-profile-id" className="text-sm font-medium">
          Inspect eligible synthetic profile UUID
        </label>
        <div className="flex flex-wrap items-center gap-2">
          <input
            id="shortlist-profile-id"
            className="flex-1 rounded-r-sm border border-border-strong p-2 font-mono text-sm"
            aria-invalid={Boolean(lookupFieldError)}
            aria-describedby={lookupFieldError ? "err-shortlist-profile-id" : undefined}
            placeholder="00000000-0000-4000-8000-000000000000"
            value={lookupId}
            onChange={(e) => {
              setLookupId(e.target.value);
              setLookupFieldError("");
            }}
          />
          <Button
            type="submit"
            variant="secondary"
            loading={inspecting}
            disabled={inspecting || busyAction !== null}
          >
            Inspect profile
          </Button>
        </div>
        {lookupFieldError && (
          <p id="err-shortlist-profile-id" className="text-sm text-error-text">
            {lookupFieldError}
          </p>
        )}
      </form>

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
            <Button
              variant="primary"
              loading={busyAction?.kind === "add" && busyAction.profileId === inspected.profileId}
              disabled={loading || inspecting || busyAction !== null}
              onClick={() => void addShortlist(inspected.profileId)}
            >
              Add to shortlist
            </Button>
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
        <p className="mt-4" aria-busy="true">
          Loading shortlist…
        </p>
      ) : items.length === 0 ? (
        <p className="mt-4 text-text-secondary">
          {hasPrior ? "No shortlisted profiles on this page." : "No eligible profiles shortlisted yet."}
        </p>
      ) : (
        <ul className="mt-4 grid gap-3">
          {items.map((proj) => {
            const skills = Array.isArray(proj.skills) ? proj.skills : [];
            const shortId = proj.profileId.slice(0, 8);
            return (
              <li key={proj.profileId} className="grid gap-2 rounded-r-sm border border-border p-3">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div>
                    <span className="font-medium">{proj.headline}</span>
                    <p className="text-xs text-text-secondary">
                      {proj.location ?? "Location unspecified"}
                      {proj.experienceBand ? ` · ${proj.experienceBand}` : ""}
                    </p>
                  </div>
                  <div className="flex flex-wrap items-center gap-2">
                    {proj.experienceBand && <StatusBadge status={proj.experienceBand} />}
                    <Button
                      variant="secondary"
                      disabled={inspecting || busyAction !== null}
                      aria-label={`Inspect shortlisted ${proj.headline} (${shortId})`}
                      onClick={() => void inspectProfile(proj.profileId)}
                    >
                      Inspect
                    </Button>
                    <Button
                      variant="secondary"
                      loading={busyAction?.kind === "remove" && busyAction.profileId === proj.profileId}
                      disabled={loading || busyAction !== null}
                      aria-label={`Remove shortlisted ${proj.headline} (${shortId})`}
                      onClick={() => void removeShortlist(proj.profileId)}
                    >
                      Remove
                    </Button>
                  </div>
                </div>
                {skills.length > 0 && (
                  <ul className="flex flex-wrap gap-2">
                    {skills.map((s) => (
                      <li
                        key={`${s.canonicalSkillId}-${s.taxonomyVersion}`}
                        className="rounded-r-sm border border-border px-2 py-1 text-xs"
                      >
                        {s.value}
                      </li>
                    ))}
                  </ul>
                )}
              </li>
            );
          })}
        </ul>
      )}
    </Card>
  );
}
