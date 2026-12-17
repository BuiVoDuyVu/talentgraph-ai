import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { AlertBanner } from "../../components/ui/AlertBanner";
import { Button } from "../../components/ui/Button";
import { Card } from "../../components/ui/Card";
import { ProvenanceChip } from "../../components/ui/ProvenanceChip";
import { StatusBadge } from "../../components/ui/StatusBadge";
import { TechnicalDetailsDrawer } from "../../components/ui/TechnicalDetailsDrawer";
import {
  ApiFailure,
  type AssertionStatus,
  type ExperienceBand,
  type FactResult,
  type FactType,
  type Profile,
  type ProfileFact,
} from "../../lib/api";
import { useAuth } from "../auth/AuthProvider";
import { CandidateJobSearchPanel } from "../discovery/CandidateJobSearchPanel";
import { CandidateRecommendationsPanel } from "../discovery/CandidateRecommendationsPanel";
import { CandidateResumesPanel } from "../resumes/CandidateResumesPanel";
import { CandidateApplicationsPanel } from "./CandidateApplicationsPanel";
import { CandidateCleanupPanel } from "./CandidateCleanupPanel";

const BANDS: ExperienceBand[] = ["ENTRY", "MID", "SENIOR"];
const FACT_TYPES: FactType[] = ["SKILL", "EXPERIENCE", "EDUCATION", "PROJECT", "CERTIFICATE", "LANGUAGE"];

function parseQuotedRevision(etag: string | null): number | null {
  if (!etag) return null;
  const match = /^"(0|[1-9][0-9]{0,15})"$/.exec(etag.trim());
  return match ? Number(match[1]) : null;
}

function mapFieldErrors(failure: ApiFailure | null): Record<string, string> {
  const out: Record<string, string> = {};
  for (const item of failure?.detail?.fieldErrors ?? []) {
    out[item.field] = "Check this value and try again.";
  }
  return out;
}

export function CandidateProfileWorkspace() {
  const { authedFetchWithMeta } = useAuth();
  const [profile, setProfile] = useState<Profile | null>(null);
  const [profileEtag, setProfileEtag] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [missingProfile, setMissingProfile] = useState(false);
  const [busy, setBusy] = useState(false);
  const [conflict, setConflict] = useState(false);
  const [notice, setNotice] = useState("");
  const [error, setError] = useState("");
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [correlationId, setCorrelationId] = useState<string | null>(null);

  const [headline, setHeadline] = useState("");
  const [location, setLocation] = useState("");
  const [experienceBand, setExperienceBand] = useState<string>("ENTRY");

  const [factType, setFactType] = useState<FactType>("PROJECT");
  const [factValue, setFactValue] = useState("");
  const [assertionStatus, setAssertionStatus] = useState<AssertionStatus>("SUPPORTED");
  const [skillId, setSkillId] = useState("");
  const [taxonomyVersion, setTaxonomyVersion] = useState("v1");
  const [cleanupRefreshToken, setCleanupRefreshToken] = useState(0);
  const [inspectJobId, setInspectJobId] = useState<string | null>(null);
  const [inspectJobTitle, setInspectJobTitle] = useState<string | null>(null);
  const [inspectJobSeq, setInspectJobSeq] = useState(0);
  const inspectTriggerRef = useRef<HTMLButtonElement | null>(null);
  const profileSeqRef = useRef(0);

  const handleInspectJobFromSearch = useCallback(
    (jobId: string, jobTitle: string, trigger: HTMLButtonElement | null) => {
      inspectTriggerRef.current = trigger;
      setInspectJobId(jobId);
      setInspectJobTitle(jobTitle);
      setInspectJobSeq((n) => n + 1);
    },
    [],
  );

  const handleActivityCorrelationId = useCallback((cid: string | null) => {
    if (cid) setCorrelationId(cid);
  }, []);

  const syncProfileState = useCallback((data: Profile, etag: string | null) => {
    const normalized: Profile = { ...data, facts: Array.isArray(data?.facts) ? data.facts : [] };
    setProfile(normalized);
    setProfileEtag(etag ?? `"${normalized.revision}"`);
    setMissingProfile(false);
    setConflict(false);
    setHeadline(normalized.headline ?? "");
    setLocation(normalized.location ?? "");
    setExperienceBand(normalized.experienceBand ?? "");
  }, []);

  const load = useCallback(async () => {
    const seq = ++profileSeqRef.current;
    setLoading(true);
    setError("");
    setFieldErrors({});
    setConflict(false);
    setCorrelationId(null);
    try {
      const {
        data,
        etag,
        correlationId: cid,
      } = await authedFetchWithMeta<Profile>("profile", { method: "GET" });
      if (seq !== profileSeqRef.current) return;
      setCorrelationId(cid);
      syncProfileState(data, etag);
    } catch (failure) {
      if (seq !== profileSeqRef.current) return;
      if (
        failure instanceof ApiFailure &&
        failure.status === 409 &&
        failure.detail?.errorCode === "INVALID_STATE"
      ) {
        setProfile(null);
        setProfileEtag(null);
        setMissingProfile(true);
      } else {
        const res = failure instanceof ApiFailure ? failure : null;
        setCorrelationId(res?.correlationId ?? null);
        setError("Could not load your profile. Try again.");
      }
    } finally {
      if (seq === profileSeqRef.current) setLoading(false);
    }
  }, [authedFetchWithMeta, syncProfileState]);

  useEffect(() => {
    void load();
  }, [load]);

  const reloadProfileInPlace = useCallback(async () => {
    const seq = ++profileSeqRef.current;
    const {
      data,
      etag,
      correlationId: cid,
    } = await authedFetchWithMeta<Profile>("profile", { method: "GET" });
    if (seq !== profileSeqRef.current) return;
    if (cid) setCorrelationId(cid);
    syncProfileState(data, etag);
  }, [authedFetchWithMeta, syncProfileState]);

  const refreshProfileSilently = useCallback(async () => {
    try {
      await reloadProfileInPlace();
    } catch {
      // Keep current workspace visible if background refresh fails; user can click Reload.
    }
  }, [reloadProfileInPlace]);

  async function createProfile(event: FormEvent) {
    event.preventDefault();
    if (!headline.trim()) {
      setFieldErrors({ headline: "Enter a profile headline." });
      return;
    }
    setBusy(true);
    setError("");
    setNotice("");
    setFieldErrors({});
    setCorrelationId(null);
    try {
      const body: Record<string, unknown> = { headline: headline.trim(), syntheticFixture: true };
      if (location.trim()) body.location = location.trim();
      if (experienceBand) body.experienceBand = experienceBand;
      const {
        data,
        etag,
        correlationId: cid,
      } = await authedFetchWithMeta<Profile>("profile", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body),
      });
      setCorrelationId(cid);
      syncProfileState(data, etag);
      setNotice("Private synthetic profile created.");
    } catch (failure) {
      const res = failure instanceof ApiFailure ? failure : null;
      setCorrelationId(res?.correlationId ?? null);
      setFieldErrors(mapFieldErrors(res));
      setError(
        res?.status === 422
          ? "Check your headline and optional profile details."
          : "Could not create profile.",
      );
    } finally {
      setBusy(false);
    }
  }

  async function saveMetadata(event: FormEvent) {
    event.preventDefault();
    if (!profile) return;
    if (!headline.trim()) {
      setFieldErrors({ headline: "Enter a profile headline." });
      return;
    }
    setBusy(true);
    setError("");
    setNotice("");
    setFieldErrors({});
    setConflict(false);
    setCorrelationId(null);
    try {
      const patch: Record<string, unknown> = {
        expectedRevision: profile.revision,
        headline: headline.trim(),
        location: location.trim() || null,
        experienceBand: experienceBand || null,
      };
      const {
        data,
        etag,
        correlationId: cid,
      } = await authedFetchWithMeta<Profile>("profile", {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(patch),
      });
      setCorrelationId(cid);
      syncProfileState(data, etag);
      setNotice("Profile saved.");
    } catch (failure) {
      const res = failure instanceof ApiFailure ? failure : null;
      setCorrelationId(res?.correlationId ?? null);
      setFieldErrors(mapFieldErrors(res));
      if (res?.status === 409) {
        setConflict(true);
        setError("Your profile changed elsewhere. Reload latest data before saving again.");
      } else {
        setError(
          res?.status === 422 ? "Provide at least one changed valid field." : "Could not update profile.",
        );
      }
    } finally {
      setBusy(false);
    }
  }

  async function toggleOptIn(nextOptIn: boolean) {
    if (!profile) return;
    setBusy(true);
    setError("");
    setNotice("");
    setFieldErrors({});
    setConflict(false);
    setCorrelationId(null);
    try {
      const {
        data,
        etag,
        correlationId: cid,
      } = await authedFetchWithMeta<Profile>("profile", {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ expectedRevision: profile.revision, discoveryOptIn: nextOptIn }),
      });
      setCorrelationId(cid);
      syncProfileState(data, etag);
      setNotice(
        nextOptIn
          ? "Discovery opt-in enabled for verified synthetic profile."
          : "Profile returned to private mode.",
      );
    } catch (failure) {
      const res = failure instanceof ApiFailure ? failure : null;
      setCorrelationId(res?.correlationId ?? null);
      setFieldErrors(mapFieldErrors(res));
      if (res?.status === 409) {
        setConflict(true);
        setError("Revision conflict. Reload your profile first.");
      } else {
        setError(
          res?.status === 422
            ? "Discovery opt-in requires a server-verified synthetic fixture. Your profile remains private."
            : "Could not update discovery setting.",
        );
      }
    } finally {
      setBusy(false);
    }
  }

  async function addManualFact(event: FormEvent) {
    event.preventDefault();
    if (!profile) return;
    const localErrors: Record<string, string> = {};
    if (!factValue.trim()) localErrors.value = "Enter an assertion value.";
    if (factType === "SKILL" && !skillId.trim())
      localErrors.canonicalSkillId = "Enter a canonical skill UUID.";
    if (factType === "SKILL" && !taxonomyVersion.trim())
      localErrors.taxonomyVersion = "Enter a taxonomy version.";
    if (Object.keys(localErrors).length > 0) {
      setFieldErrors(localErrors);
      return;
    }
    setBusy(true);
    setError("");
    setNotice("");
    setFieldErrors({});
    setConflict(false);
    setCorrelationId(null);
    try {
      const body: Record<string, unknown> = {
        expectedRevision: profile.revision,
        action: "MANUAL",
        factType,
        value: factValue.trim(),
        assertionStatus,
      };
      if (factType === "SKILL") {
        body.canonicalSkillId = skillId.trim();
        body.taxonomyVersion = taxonomyVersion.trim();
      }
      const {
        data: result,
        etag,
        correlationId: cid,
      } = await authedFetchWithMeta<FactResult>("profile/facts", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body),
      });
      setCorrelationId(cid);
      setProfileEtag(etag ?? `"${result.revision}"`);
      setProfile((prev) =>
        prev ? { ...prev, revision: result.revision, facts: [...prev.facts, result.fact] } : prev,
      );
      setFactValue("");
      setSkillId("");
      setNotice("Independent owner assertion saved.");
    } catch (failure) {
      const res = failure instanceof ApiFailure ? failure : null;
      setCorrelationId(res?.correlationId ?? null);
      setFieldErrors(mapFieldErrors(res));
      if (res?.status === 409 && res.detail?.errorCode === "REVISION_CONFLICT") {
        setConflict(true);
        setError("Revision conflict. Reload your profile before adding assertions.");
      } else if (res?.status === 409 && res.detail?.errorCode === "INTENT_CONFLICT") {
        setError("That skill assertion already exists. Update or remove the existing entry.");
      } else {
        setError(
          res?.status === 422
            ? "Check the fact fields (skills require a valid UUID and taxonomy version)."
            : "Could not add assertion.",
        );
      }
    } finally {
      setBusy(false);
    }
  }

  async function keepIndependently(fact: ProfileFact) {
    if (!profile) return;
    setBusy(true);
    setError("");
    setNotice("");
    setFieldErrors({});
    setConflict(false);
    setCorrelationId(null);
    try {
      const body: Record<string, unknown> = {
        expectedRevision: profile.revision,
        action: "KEEP_INDEPENDENTLY",
        factType: fact.factType,
        value: fact.value,
        assertionStatus: "SUPPORTED",
      };
      if (fact.factType === "SKILL") {
        body.canonicalSkillId = fact.canonicalSkillId;
        body.taxonomyVersion = fact.taxonomyVersion;
      }
      const {
        data: result,
        etag,
        correlationId: cid,
      } = await authedFetchWithMeta<FactResult>(`profile/facts/${fact.factId}`, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body),
      });
      setCorrelationId(cid);
      setProfileEtag(etag ?? `"${result.revision}"`);
      setProfile((prev) =>
        prev
          ? {
              ...prev,
              revision: result.revision,
              facts: prev.facts.map((item) => (item.factId === fact.factId ? result.fact : item)),
            }
          : prev,
      );
      setNotice("Assertion saved independently on your profile with CV provenance cleared.");
    } catch (failure) {
      const res = failure instanceof ApiFailure ? failure : null;
      setCorrelationId(res?.correlationId ?? null);
      if (res?.status === 409 && res.detail?.errorCode === "REVISION_CONFLICT") {
        setConflict(true);
        setError("Revision conflict. Reload your profile before converting provenance.");
      } else {
        setError("Could not convert assertion provenance. Reload and try again.");
      }
    } finally {
      setBusy(false);
    }
  }

  async function removeFact(fact: ProfileFact) {
    if (!profile) return;
    setBusy(true);
    setError("");
    setNotice("");
    setFieldErrors({});
    setConflict(false);
    setCorrelationId(null);
    try {
      const ifMatch = profileEtag ?? `"${profile.revision}"`;
      const { etag, correlationId: cid } = await authedFetchWithMeta<void>(`profile/facts/${fact.factId}`, {
        method: "DELETE",
        ifMatch,
      });
      setCorrelationId(cid);
      const serverRevision = parseQuotedRevision(etag);
      const nextRevision = serverRevision ?? profile.revision + 1;
      setProfileEtag(etag ?? `"${nextRevision}"`);
      setProfile((prev) =>
        prev
          ? {
              ...prev,
              revision: nextRevision,
              facts: prev.facts.filter((item) => item.factId !== fact.factId),
            }
          : prev,
      );
      setNotice("Assertion removed. Skill state is now unknown unless asserted again.");
    } catch (failure) {
      const res = failure instanceof ApiFailure ? failure : null;
      setCorrelationId(res?.correlationId ?? null);
      if (res?.status === 409) {
        setConflict(true);
        setError("Revision conflict. Reload before deleting again.");
      } else {
        setError("Could not remove assertion.");
      }
    } finally {
      setBusy(false);
    }
  }

  if (loading)
    return (
      <>
        <h1>Candidate workspace</h1>
        <Card aria-busy="true">
          <p>Loading profile…</p>
        </Card>
      </>
    );

  return (
    <div className="grid gap-6">
      <h1>Candidate workspace</h1>
      <AlertBanner tone="warning">
        Synthetic data only. Profiles start private and never expose real personal details.
      </AlertBanner>
      {notice && <AlertBanner tone="success">{notice}</AlertBanner>}
      {error && (
        <AlertBanner tone="error">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span>{error}</span>
            {conflict && (
              <Button variant="secondary" disabled={busy} onClick={() => void load()}>
                Reload latest profile
              </Button>
            )}
          </div>
        </AlertBanner>
      )}

      {!missingProfile && !profile ? (
        <Card>
          <h2>Profile unavailable</h2>
          <p className="mt-2 text-text-secondary">We could not load your profile right now.</p>
          <div className="mt-4">
            <Button variant="primary" onClick={() => void load()}>
              Retry
            </Button>
          </div>
        </Card>
      ) : missingProfile ? (
        <Card>
          <form onSubmit={createProfile} noValidate className="grid max-w-xl gap-4" aria-busy={busy}>
            <h2>Create synthetic profile</h2>
            <label htmlFor="profile-headline">Headline</label>
            <input
              id="profile-headline"
              aria-invalid={Boolean(fieldErrors.headline)}
              aria-describedby={fieldErrors.headline ? "err-headline" : undefined}
              className="rounded-r-sm border border-border-strong p-3"
              value={headline}
              onChange={(e) => setHeadline(e.target.value)}
            />
            {fieldErrors.headline && (
              <p id="err-headline" className="text-sm text-error-text">
                {fieldErrors.headline}
              </p>
            )}
            <label htmlFor="profile-location">Location (optional)</label>
            <input
              id="profile-location"
              aria-invalid={Boolean(fieldErrors.location)}
              aria-describedby={fieldErrors.location ? "err-location" : undefined}
              className="rounded-r-sm border border-border-strong p-3"
              value={location}
              onChange={(e) => setLocation(e.target.value)}
            />
            {fieldErrors.location && (
              <p id="err-location" className="text-sm text-error-text">
                {fieldErrors.location}
              </p>
            )}
            <label htmlFor="profile-band">Experience band</label>
            <select
              id="profile-band"
              aria-invalid={Boolean(fieldErrors.experienceBand)}
              aria-describedby={fieldErrors.experienceBand ? "err-band" : undefined}
              className="rounded-r-sm border border-border-strong p-3"
              value={experienceBand}
              onChange={(e) => setExperienceBand(e.target.value)}
            >
              <option value="">Unspecified</option>
              {BANDS.map((b) => (
                <option key={b} value={b}>
                  {b}
                </option>
              ))}
            </select>
            {fieldErrors.experienceBand && (
              <p id="err-band" className="text-sm text-error-text">
                {fieldErrors.experienceBand}
              </p>
            )}
            <Button type="submit" loading={busy}>
              Create private profile
            </Button>
          </form>
        </Card>
      ) : (
        profile && (
          <>
            <nav
              aria-label="Candidate workspace sections"
              className="flex flex-wrap items-center gap-2 text-sm"
            >
              <a
                className="inline-flex min-h-11 items-center rounded-r-sm border border-border bg-surface px-3 font-medium text-violet-dark hover:bg-lavender"
                href="#cand-recommendations"
              >
                AI Matching
              </a>
              <a
                className="inline-flex min-h-11 items-center rounded-r-sm border border-border bg-surface px-3 font-medium text-violet-dark hover:bg-lavender"
                href="#cand-search"
              >
                Hybrid search
              </a>
              <a
                className="inline-flex min-h-11 items-center rounded-r-sm border border-border bg-surface px-3 font-medium text-violet-dark hover:bg-lavender"
                href="#cand-dashboard"
              >
                Dashboard
              </a>
              <a
                className="inline-flex min-h-11 items-center rounded-r-sm border border-border bg-surface px-3 font-medium text-violet-dark hover:bg-lavender"
                href="#cand-saved"
              >
                Saved jobs
              </a>
              <a
                className="inline-flex min-h-11 items-center rounded-r-sm border border-border bg-surface px-3 font-medium text-violet-dark hover:bg-lavender"
                href="#cand-applications"
              >
                My applications
              </a>
              <a
                className="inline-flex min-h-11 items-center rounded-r-sm border border-border bg-surface px-3 font-medium text-violet-dark hover:bg-lavender"
                href="#cand-resumes"
              >
                Synthetic CV
              </a>
              <a
                className="inline-flex min-h-11 items-center rounded-r-sm border border-border bg-surface px-3 font-medium text-violet-dark hover:bg-lavender"
                href="#cand-profile"
              >
                Profile &amp; provenance
              </a>
              <a
                className="inline-flex min-h-11 items-center rounded-r-sm border border-border bg-surface px-3 font-medium text-violet-dark hover:bg-lavender"
                href="#cand-cleanups"
              >
                Cleanup receipts
              </a>
            </nav>
            <CandidateRecommendationsPanel
              profileRevision={profile.revision}
              externalInspectJobId={inspectJobId}
              externalInspectJobTitle={inspectJobTitle}
              externalInspectTriggerRef={inspectTriggerRef}
              externalInspectSeq={inspectJobSeq}
              onCorrelationId={handleActivityCorrelationId}
            />
            <CandidateJobSearchPanel
              onInspectJob={handleInspectJobFromSearch}
              onCorrelationId={handleActivityCorrelationId}
            />
            <CandidateApplicationsPanel onCorrelationId={handleActivityCorrelationId} />
            <CandidateResumesPanel
              profileId={profile.profileId}
              profileRevision={profile.revision}
              onFactSaved={(result, etag) => {
                setProfileEtag(etag ?? `"${result.revision}"`);
                setProfile((prev) =>
                  prev ? { ...prev, revision: result.revision, facts: [...prev.facts, result.fact] } : prev,
                );
                setConflict(false);
                setNotice("Profile assertion updated from Evidence Inspector.");
              }}
              onReloadProfile={reloadProfileInPlace}
              onCorrelationId={handleActivityCorrelationId}
              onResumeDeleted={() => {
                setCleanupRefreshToken((n) => n + 1);
                void refreshProfileSilently();
              }}
            />
            <Card id="cand-profile">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <h2>Profile &amp; discovery privacy</h2>
                <div className="flex items-center gap-2">
                  <Button variant="secondary" disabled={busy} onClick={() => void load()}>
                    Reload
                  </Button>
                  <Button
                    variant={profile.discoveryOptIn ? "secondary" : "primary"}
                    loading={busy}
                    onClick={() => void toggleOptIn(!profile.discoveryOptIn)}
                  >
                    {profile.discoveryOptIn ? "Opt out of discovery" : "Request discovery opt-in"}
                  </Button>
                </div>
              </div>
              <p className="mt-2 text-sm text-text-secondary">
                Visibility:{" "}
                <strong>{profile.discoveryOptIn ? "Opted in (verified synthetic)" : "Private"}</strong>
                {" · "}Fixture verification:{" "}
                <strong>{profile.syntheticFixture ? "Verified" : "Unverified"}</strong>
              </p>
              <form onSubmit={saveMetadata} noValidate className="mt-4 grid max-w-xl gap-4" aria-busy={busy}>
                <label htmlFor="edit-headline">Headline</label>
                <input
                  id="edit-headline"
                  aria-invalid={Boolean(fieldErrors.headline)}
                  aria-describedby={fieldErrors.headline ? "err-edit-headline" : undefined}
                  className="rounded-r-sm border border-border-strong p-3"
                  value={headline}
                  onChange={(e) => setHeadline(e.target.value)}
                />
                {fieldErrors.headline && (
                  <p id="err-edit-headline" className="text-sm text-error-text">
                    {fieldErrors.headline}
                  </p>
                )}
                <label htmlFor="edit-location">Location</label>
                <input
                  id="edit-location"
                  aria-invalid={Boolean(fieldErrors.location)}
                  aria-describedby={fieldErrors.location ? "err-edit-location" : undefined}
                  className="rounded-r-sm border border-border-strong p-3"
                  value={location}
                  onChange={(e) => setLocation(e.target.value)}
                />
                {fieldErrors.location && (
                  <p id="err-edit-location" className="text-sm text-error-text">
                    {fieldErrors.location}
                  </p>
                )}
                <label htmlFor="edit-band">Experience band</label>
                <select
                  id="edit-band"
                  className="rounded-r-sm border border-border-strong p-3"
                  value={experienceBand}
                  onChange={(e) => setExperienceBand(e.target.value)}
                >
                  <option value="">Unspecified</option>
                  {BANDS.map((b) => (
                    <option key={b} value={b}>
                      {b}
                    </option>
                  ))}
                </select>
                <Button type="submit" loading={busy}>
                  Save profile
                </Button>
              </form>
            </Card>

            <Card>
              <h2>Profile assertions &amp; provenance (D2)</h2>
              {profile.facts.length === 0 ? (
                <p className="mt-2 text-text-secondary">
                  No assertions recorded yet. Unasserted skills remain unknown.
                </p>
              ) : (
                <ul className="mt-4 grid gap-3">
                  {profile.facts.map((fact) => (
                    <li
                      key={fact.factId}
                      className="flex flex-wrap items-center justify-between gap-3 rounded-r-sm border border-border p-3"
                    >
                      <div className="grid gap-1">
                        <span className="font-medium">
                          {fact.factType}: {fact.value}
                        </span>
                        <div className="flex flex-wrap items-center gap-2">
                          <StatusBadge status={fact.assertionStatus} />
                          <ProvenanceChip source={fact.provenanceKind} />
                        </div>
                      </div>
                      <div className="flex items-center gap-2">
                        {fact.provenanceKind === "EXTRACTION_ACCEPTED" && (
                          <Button
                            variant="secondary"
                            disabled={busy}
                            onClick={() => void keepIndependently(fact)}
                          >
                            Keep independently
                          </Button>
                        )}
                        <Button
                          variant="destructive"
                          disabled={busy}
                          aria-label={`Remove ${fact.value}`}
                          onClick={() => void removeFact(fact)}
                        >
                          Remove
                        </Button>
                      </div>
                    </li>
                  ))}
                </ul>
              )}
              <form
                onSubmit={addManualFact}
                noValidate
                className="mt-6 grid max-w-xl gap-3 border-t border-border pt-4"
                aria-busy={busy}
              >
                <h3>Add owner-authored assertion</h3>
                <label htmlFor="fact-type">Fact type</label>
                <select
                  id="fact-type"
                  className="rounded-r-sm border border-border-strong p-3"
                  value={factType}
                  onChange={(e) => setFactType(e.target.value as FactType)}
                >
                  {FACT_TYPES.map((t) => (
                    <option key={t} value={t}>
                      {t}
                    </option>
                  ))}
                </select>
                <label htmlFor="fact-status">Assertion status</label>
                <select
                  id="fact-status"
                  className="rounded-r-sm border border-border-strong p-3"
                  value={assertionStatus}
                  onChange={(e) => setAssertionStatus(e.target.value as AssertionStatus)}
                >
                  <option value="SUPPORTED">SUPPORTED</option>
                  <option value="CONFIRMED_MISSING">CONFIRMED_MISSING</option>
                </select>
                <label htmlFor="fact-value">Value</label>
                <input
                  id="fact-value"
                  aria-invalid={Boolean(fieldErrors.value)}
                  aria-describedby={fieldErrors.value ? "err-fact-value" : undefined}
                  className="rounded-r-sm border border-border-strong p-3"
                  value={factValue}
                  onChange={(e) => setFactValue(e.target.value)}
                />
                {fieldErrors.value && (
                  <p id="err-fact-value" className="text-sm text-error-text">
                    {fieldErrors.value}
                  </p>
                )}
                {factType === "SKILL" && (
                  <>
                    <label htmlFor="fact-skill-id">Canonical skill UUID</label>
                    <input
                      id="fact-skill-id"
                      aria-invalid={Boolean(fieldErrors.canonicalSkillId)}
                      aria-describedby={fieldErrors.canonicalSkillId ? "err-skill-id" : undefined}
                      className="rounded-r-sm border border-border-strong p-3 font-mono"
                      value={skillId}
                      onChange={(e) => setSkillId(e.target.value)}
                    />
                    {fieldErrors.canonicalSkillId && (
                      <p id="err-skill-id" className="text-sm text-error-text">
                        {fieldErrors.canonicalSkillId}
                      </p>
                    )}
                    <label htmlFor="fact-taxonomy">Taxonomy version</label>
                    <input
                      id="fact-taxonomy"
                      aria-invalid={Boolean(fieldErrors.taxonomyVersion)}
                      aria-describedby={fieldErrors.taxonomyVersion ? "err-taxonomy" : undefined}
                      className="rounded-r-sm border border-border-strong p-3"
                      value={taxonomyVersion}
                      onChange={(e) => setTaxonomyVersion(e.target.value)}
                    />
                    {fieldErrors.taxonomyVersion && (
                      <p id="err-taxonomy" className="text-sm text-error-text">
                        {fieldErrors.taxonomyVersion}
                      </p>
                    )}
                  </>
                )}
                <Button type="submit" loading={busy}>
                  Add assertion
                </Button>
              </form>
            </Card>
          </>
        )
      )}
      <CandidateCleanupPanel
        profileId={profile?.profileId ?? null}
        refreshToken={cleanupRefreshToken}
        onCorrelationId={handleActivityCorrelationId}
        onProfileDeleted={() => {
          profileSeqRef.current++;
          setProfile(null);
          setProfileEtag(null);
          setMissingProfile(true);
        }}
      />
      {(profile || correlationId) && (
        <TechnicalDetailsDrawer
          revision={profile?.revision}
          ETag={profileEtag ?? undefined}
          correlationId={correlationId ?? undefined}
        />
      )}
    </div>
  );
}
