import { type RefObject, useCallback, useEffect, useRef, useState } from "react";
import { AlertBanner } from "../../components/ui/AlertBanner";
import { Button } from "../../components/ui/Button";
import { StatusBadge } from "../../components/ui/StatusBadge";
import {
  ApiFailure,
  type EvidenceSpan,
  type ExtractionSuggestion,
  type ExtractionView,
  type FactAction,
  type FactResult,
} from "../../lib/api";
import { useAuth } from "../auth/AuthProvider";

export interface EvidenceInspectorPanelProps {
  resumeId: string;
  profileRevision: number;
  onFactSaved: (result: FactResult, etag: string | null) => void;
  onReloadProfile: () => Promise<void>;
  onRequestRevisedUpload: () => void;
  onClose: () => void;
  onCorrelationId?: (cid: string | null) => void;
}

const REVISION_CONFLICT_MESSAGE =
  "Your profile changed elsewhere. Reload latest profile revision before saving another assertion.";

type LoadKind = "loading" | "ready" | "pending" | "invalid_state" | "not_found" | "error";
type SaveAction = Extract<FactAction, "ACCEPT_FROM_CV" | "KEEP_INDEPENDENTLY">;

interface IndexedSpan {
  index: number;
  span: EvidenceSpan;
}

interface SanitizedSuggestion {
  suggestion: ExtractionSuggestion;
  validSpans: IndexedSpan[];
}

interface SanitizedExtraction {
  view: ExtractionView;
  items: SanitizedSuggestion[];
}

function isValidEvidenceSpan(span: unknown): span is EvidenceSpan {
  if (!span || typeof span !== "object") return false;
  const candidate = span as Record<string, unknown>;
  return (
    candidate.path === "/text" &&
    typeof candidate.start === "number" &&
    typeof candidate.end === "number" &&
    Number.isInteger(candidate.start) &&
    Number.isInteger(candidate.end) &&
    candidate.start >= 0 &&
    candidate.start < candidate.end
  );
}

function extractValidSpans(rawSpans: unknown): IndexedSpan[] {
  if (!Array.isArray(rawSpans)) return [];
  const valid: IndexedSpan[] = [];
  rawSpans.forEach((span, index) => {
    if (isValidEvidenceSpan(span)) {
      valid.push({ index, span });
    }
  });
  return valid;
}

function sanitizeExtraction(data: ExtractionView): SanitizedExtraction {
  const rawList = Array.isArray(data?.suggestions) ? data.suggestions : [];
  const items = rawList.map((suggestion) => ({
    suggestion,
    validSpans: extractValidSpans(suggestion.evidence),
  }));
  const view: ExtractionView = {
    ...data,
    suggestions: rawList,
    unknownFields: Array.isArray(data?.unknownFields) ? data.unknownFields : [],
  };
  return { view, items };
}

function hasMappedSkillIdentity(suggestion: ExtractionSuggestion): boolean {
  if (suggestion.factType !== "SKILL") return true;
  return (
    suggestion.ambiguityStatus === "MAPPED" &&
    Boolean(suggestion.canonicalSkillId) &&
    Boolean(suggestion.taxonomyVersion)
  );
}

function disabledSaveReason(suggestion: ExtractionSuggestion): string | null {
  if (hasMappedSkillIdentity(suggestion)) return null;
  const taxonomy = suggestion.taxonomyVersion
    ? `taxonomy ${suggestion.taxonomyVersion}`
    : "the extraction taxonomy";
  if (suggestion.ambiguityStatus === "AMBIGUOUS") {
    return `This term matches multiple canonical skills in ${taxonomy}. A single match is required to save.`;
  }
  if (suggestion.ambiguityStatus === "UNMAPPED") {
    return `This term has no match in ${taxonomy}. The original wording is preserved.`;
  }
  return "A canonical skill and its taxonomy version are required to save.";
}

function buildFactBody(
  item: SanitizedSuggestion,
  suggestionIndex: number,
  action: SaveAction,
  extractionId: string,
  expectedRevision: number,
): Record<string, unknown> {
  const { suggestion, validSpans } = item;
  const body: Record<string, unknown> = {
    expectedRevision,
    action,
    factType: suggestion.factType,
    value: suggestion.value,
    assertionStatus: "SUPPORTED",
  };
  if (suggestion.factType === "SKILL") {
    body.canonicalSkillId = suggestion.canonicalSkillId;
    body.taxonomyVersion = suggestion.taxonomyVersion;
  }
  const firstSpan = validSpans[0];
  if (action === "ACCEPT_FROM_CV" && firstSpan) {
    body.extractionId = extractionId;
    body.evidencePath = `/suggestions/${suggestionIndex}/evidence/${firstSpan.index}`;
  }
  return body;
}

function classifyLoadFailure(failure: ApiFailure | null): { kind: LoadKind; message: string } {
  if (failure?.status === 409 && failure.detail?.errorCode === "EXTRACTION_PENDING") {
    return {
      kind: "pending",
      message:
        "Stage 2 extraction is still running on the server. Wait and select Refresh extraction — progress is strictly server-driven.",
    };
  }
  if (failure?.status === 409 && failure.detail?.errorCode === "INVALID_STATE") {
    return {
      kind: "invalid_state",
      message:
        "No committed Stage 2 extraction is available for this resume. It may not have passed Stage 1 screening or extraction validation.",
    };
  }
  if (failure?.status === 404) {
    return { kind: "not_found", message: "This resume or its committed extraction is no longer available." };
  }
  return { kind: "error", message: "Could not load Stage 2 extraction details. Try again." };
}

function classifySaveFailure(failure: ApiFailure | null): { conflict: boolean; message: string } {
  const code = failure?.detail?.errorCode;
  if (failure?.status === 409 && code === "REVISION_CONFLICT") {
    return { conflict: true, message: REVISION_CONFLICT_MESSAGE };
  }
  if (failure?.status === 409 && code === "INTENT_CONFLICT") {
    return { conflict: false, message: "That skill assertion already exists on your profile." };
  }
  if (failure?.status === 422 && code === "INVALID_EVIDENCE") {
    return {
      conflict: false,
      message: "Evidence reference is stale or invalid. Refresh extraction before trying again.",
    };
  }
  return { conflict: false, message: "Could not save this assertion to your profile. Try again." };
}

function InspectorHeader({
  headingRef,
  loading,
  busy,
  onRefresh,
  onClose,
}: {
  headingRef: RefObject<HTMLHeadingElement>;
  loading: boolean;
  busy: boolean;
  onRefresh: () => void;
  onClose: () => void;
}) {
  return (
    <div className="flex flex-wrap items-start justify-between gap-3">
      <div>
        <h3
          id="c4-inspector-heading"
          ref={headingRef}
          tabIndex={-1}
          className="font-display text-lg font-semibold text-surface"
        >
          Evidence Inspector (C4)
        </h3>
        <p className="mt-1 text-xs text-lavender">
          Inspect server-validated code-point spans before accepting into your profile. Raw CV downloads are
          disabled.
        </p>
      </div>
      <div className="flex flex-wrap items-center gap-2">
        <Button variant="secondary" disabled={loading || busy} onClick={onRefresh}>
          Refresh extraction
        </Button>
        <Button variant="secondary" disabled={busy} onClick={onClose}>
          Close inspector
        </Button>
      </div>
    </div>
  );
}

function SuggestionSpans({ value, validSpans }: { value: string; validSpans: IndexedSpan[] }) {
  if (validSpans.length === 0) {
    return (
      <p className="text-xs text-warning-soft">No validated evidence span available for CV acceptance.</p>
    );
  }
  return (
    <ul className="flex flex-wrap gap-2" aria-label={`Validated evidence spans for ${value}`}>
      {validSpans.map(({ index, span }) => (
        <li
          key={`${span.path}:${span.start}:${span.end}:${index}`}
          className="rounded-r-sm border border-indigo bg-navy-deep px-2.5 py-1 font-mono text-xs text-cyan"
        >
          {span.path} [{span.start}..{span.end})
        </li>
      ))}
    </ul>
  );
}

interface SuggestionRowProps {
  item: SanitizedSuggestion;
  index: number;
  busyKey: string | null;
  savedAction: SaveAction | undefined;
  revisionConflict: boolean;
  onSave: (item: SanitizedSuggestion, index: number, action: SaveAction) => void;
}

function SuggestionRow({ item, index, busyKey, savedAction, revisionConflict, onSave }: SuggestionRowProps) {
  const { suggestion, validSpans } = item;
  const skillReason = disabledSaveReason(suggestion);
  const acceptDisabled =
    revisionConflict || busyKey !== null || Boolean(skillReason) || validSpans.length === 0;
  const keepDisabled = revisionConflict || busyKey !== null || Boolean(skillReason);

  return (
    <li className="grid gap-2.5 rounded-r-sm border border-indigo bg-navy-sidebar p-3.5 text-surface">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div className="grid gap-1">
          <p className="text-sm font-semibold text-surface">
            <span className="font-mono text-xs uppercase text-cyan">{suggestion.factType}</span> ·{" "}
            {suggestion.value}
          </p>
          {suggestion.originalTerm !== suggestion.value && (
            <p className="text-xs text-lavender">Original term: {suggestion.originalTerm}</p>
          )}
        </div>
        <div className="flex flex-wrap items-center gap-2">
          {suggestion.ambiguityStatus && <StatusBadge status={suggestion.ambiguityStatus} />}
          {savedAction && (
            <span className="chip bg-emerald-soft text-emerald-text">
              {savedAction === "ACCEPT_FROM_CV" ? "Accepted from CV" : "Saved independently"}
            </span>
          )}
        </div>
      </div>

      <SuggestionSpans value={suggestion.value} validSpans={validSpans} />
      {skillReason && <p className="text-xs text-lavender">{skillReason}</p>}

      <div className="flex flex-wrap items-center gap-2">
        <Button
          variant="primary"
          loading={busyKey === `${index}:ACCEPT_FROM_CV`}
          disabled={acceptDisabled}
          aria-label={`Accept ${suggestion.value} from CV`}
          onClick={() => onSave(item, index, "ACCEPT_FROM_CV")}
        >
          Accept from CV
        </Button>
        <Button
          variant="secondary"
          loading={busyKey === `${index}:KEEP_INDEPENDENTLY`}
          disabled={keepDisabled}
          aria-label={`Save ${suggestion.value} independently`}
          onClick={() => onSave(item, index, "KEEP_INDEPENDENTLY")}
        >
          Save independently
        </Button>
      </div>
    </li>
  );
}

function UnknownFieldsBox({ fields }: { fields: string[] }) {
  if (fields.length === 0) return null;
  return (
    <div className="grid gap-1.5 rounded-r-sm border border-indigo bg-navy-sidebar p-3 text-xs">
      <p className="font-medium text-lavender">
        Categories without explicit evidence (remain UNKNOWN until asserted):
      </p>
      <ul className="flex flex-wrap gap-1.5" aria-label="Unknown extraction categories">
        {fields.map((field) => (
          <li
            key={field}
            className="rounded-r-sm border border-indigo bg-navy-deep px-2 py-0.5 font-mono text-xs text-surface"
          >
            {field}
          </li>
        ))}
      </ul>
    </div>
  );
}

function ExtractionTechnicalDetails({
  extraction,
  correlationId,
}: {
  extraction: ExtractionView;
  correlationId: string | null;
}) {
  const entries: [string, string | number][] = [
    ["extractionId", extraction.extractionId],
    ["schemaVersion", extraction.schemaVersion],
    ["promptVersion", extraction.promptVersion],
    ["modelVersion", extraction.modelVersion],
    ["taxonomyVersion", extraction.taxonomyVersion],
    ["sourceRevision", extraction.sourceRevision],
  ];
  if (correlationId) entries.push(["correlationId", correlationId]);
  return (
    <details className="rounded-r-sm border border-indigo bg-navy-sidebar p-3 text-surface">
      <summary className="cursor-pointer text-sm font-medium text-lavender">Technical details</summary>
      <dl className="mt-2.5 grid gap-1.5 font-mono text-xs">
        {entries.map(([key, value]) => (
          <div key={key} className="flex flex-wrap gap-2">
            <dt className="text-cyan">{key}:</dt>
            <dd className="break-all text-surface">{value}</dd>
          </div>
        ))}
      </dl>
    </details>
  );
}

function InspectorLoadState({
  loadKind,
  statusMessage,
  onRequestRevisedUpload,
}: {
  loadKind: LoadKind;
  statusMessage: string;
  onRequestRevisedUpload: () => void;
}) {
  if (loadKind === "loading") {
    return (
      <p role="status" className="text-sm text-lavender">
        Loading validated Stage 2 extraction…
      </p>
    );
  }
  if (loadKind === "invalid_state") {
    return (
      <AlertBanner tone="warning">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <span>{statusMessage}</span>
          <Button variant="primary" onClick={onRequestRevisedUpload}>
            Upload revised synthetic CV
          </Button>
        </div>
      </AlertBanner>
    );
  }
  if (loadKind === "pending" || loadKind === "not_found" || loadKind === "error") {
    return <AlertBanner tone={loadKind === "pending" ? "info" : "error"}>{statusMessage}</AlertBanner>;
  }
  return null;
}

export function EvidenceInspectorPanel({
  resumeId,
  profileRevision,
  onFactSaved,
  onReloadProfile,
  onRequestRevisedUpload,
  onClose,
  onCorrelationId,
}: EvidenceInspectorPanelProps) {
  const { authedFetchWithMeta } = useAuth();
  const [loadKind, setLoadKind] = useState<LoadKind>("loading");
  const [extraction, setExtraction] = useState<SanitizedExtraction | null>(null);
  const [statusMessage, setStatusMessage] = useState("");
  const [actionNotice, setActionNotice] = useState("");
  const [actionError, setActionError] = useState("");
  const [revisionConflict, setRevisionConflict] = useState(false);
  const [reloadingProfile, setReloadingProfile] = useState(false);
  const [busyKey, setBusyKey] = useState<string | null>(null);
  const [savedActions, setSavedActions] = useState<Record<number, SaveAction>>({});
  const [lastCid, setLastCid] = useState<string | null>(null);

  const seqRef = useRef(0);
  const reloadSeqRef = useRef(0);
  const headingRef = useRef<HTMLHeadingElement>(null);
  const onCidRef = useRef(onCorrelationId);
  onCidRef.current = onCorrelationId;

  const recordCid = useCallback((cid: string | null | undefined) => {
    if (!cid) return;
    setLastCid(cid);
    onCidRef.current?.(cid);
  }, []);

  const loadExtraction = useCallback(async () => {
    const seq = ++seqRef.current;
    setLoadKind("loading");
    setStatusMessage("");
    setActionError("");
    try {
      const { data, correlationId } = await authedFetchWithMeta<ExtractionView>(
        `resumes/${encodeURIComponent(resumeId)}/extraction`,
        { method: "GET" },
      );
      if (seq !== seqRef.current) return;
      recordCid(correlationId);
      setExtraction(sanitizeExtraction(data));
      setLoadKind("ready");
    } catch (failure) {
      if (seq !== seqRef.current) return;
      const res = failure instanceof ApiFailure ? failure : null;
      recordCid(res?.correlationId);
      const classified = classifyLoadFailure(res);
      setExtraction(null);
      setLoadKind(classified.kind);
      setStatusMessage(classified.message);
    }
  }, [authedFetchWithMeta, recordCid, resumeId]);

  useEffect(() => {
    reloadSeqRef.current += 1;
    setSavedActions({});
    setBusyKey(null);
    setReloadingProfile(false);
    setActionNotice("");
    setActionError("");
    setRevisionConflict(false);
    void loadExtraction();
    headingRef.current?.focus();
  }, [loadExtraction]);

  useEffect(() => {
    setRevisionConflict(false);
  }, [profileRevision]);

  async function saveSuggestion(item: SanitizedSuggestion, index: number, action: SaveAction) {
    if (!extraction) return;
    const activeSeq = seqRef.current;
    setBusyKey(`${index}:${action}`);
    setActionNotice("");
    setActionError("");
    try {
      const body = buildFactBody(item, index, action, extraction.view.extractionId, profileRevision);
      const { data, etag, correlationId } = await authedFetchWithMeta<FactResult>("profile/facts", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body),
      });
      onFactSaved(data, etag);
      if (activeSeq !== seqRef.current) return;
      recordCid(correlationId);
      setSavedActions((prev) => ({ ...prev, [index]: action }));
      setActionNotice(
        action === "ACCEPT_FROM_CV"
          ? `Accepted "${item.suggestion.value}" from CV with verified evidence provenance.`
          : `Saved "${item.suggestion.value}" independently on your profile (survives resume deletion).`,
      );
    } catch (failure) {
      if (activeSeq !== seqRef.current) return;
      const res = failure instanceof ApiFailure ? failure : null;
      recordCid(res?.correlationId);
      const classified = classifySaveFailure(res);
      setRevisionConflict(classified.conflict);
      setActionError(classified.message);
    } finally {
      if (activeSeq === seqRef.current) {
        setBusyKey(null);
      }
    }
  }

  async function handleReloadProfile() {
    const activeReload = ++reloadSeqRef.current;
    setReloadingProfile(true);
    setActionError("");
    try {
      await onReloadProfile();
      if (activeReload !== reloadSeqRef.current) return;
      setRevisionConflict(false);
      setActionNotice("Profile revision reloaded. You can now save suggestions.");
    } catch (failure) {
      if (activeReload !== reloadSeqRef.current) return;
      const res = failure instanceof ApiFailure ? failure : null;
      recordCid(res?.correlationId);
      setActionError("Could not reload your profile revision. Try again.");
    } finally {
      if (activeReload === reloadSeqRef.current) {
        setReloadingProfile(false);
      }
    }
  }

  return (
    <section
      id="cand-evidence-inspector"
      aria-labelledby="c4-inspector-heading"
      aria-busy={loadKind === "loading" || busyKey !== null || reloadingProfile}
      className="inspector-dark mt-5 grid gap-4 rounded-r-md border border-indigo bg-navy-deep p-5 text-surface shadow-card"
    >
      <InspectorHeader
        headingRef={headingRef}
        loading={loadKind === "loading"}
        busy={busyKey !== null || reloadingProfile}
        onRefresh={() => void loadExtraction()}
        onClose={onClose}
      />

      {loadKind === "ready" && (
        <div className="flex flex-wrap items-center justify-between gap-2 rounded-r-sm border border-emerald-border bg-emerald-soft px-3 py-2 text-xs font-medium text-emerald-text">
          <span>Stage 1 Quality Gate: VALID → Stage 2 Extraction Complete</span>
          <span className="font-mono">Revision-checked spans (/text)</span>
        </div>
      )}

      {actionNotice && <AlertBanner tone="success">{actionNotice}</AlertBanner>}
      {(actionError || revisionConflict) && (
        <AlertBanner tone="error">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span>{actionError || REVISION_CONFLICT_MESSAGE}</span>
            {revisionConflict && (
              <Button
                variant="secondary"
                loading={reloadingProfile}
                onClick={() => void handleReloadProfile()}
              >
                Reload profile
              </Button>
            )}
          </div>
        </AlertBanner>
      )}

      <InspectorLoadState
        loadKind={loadKind}
        statusMessage={statusMessage}
        onRequestRevisedUpload={onRequestRevisedUpload}
      />

      {loadKind === "ready" && extraction && (
        <>
          {extraction.items.length === 0 ? (
            <p className="text-sm text-lavender">
              No explicit professional suggestions were extracted from this document.
            </p>
          ) : (
            <ul className="grid gap-3" aria-label="Validated Stage 2 extraction suggestions">
              {extraction.items.map((item, index) => (
                <SuggestionRow
                  key={`${item.suggestion.factType}:${item.suggestion.value}:${index}`}
                  item={item}
                  index={index}
                  busyKey={busyKey}
                  savedAction={savedActions[index]}
                  revisionConflict={revisionConflict}
                  onSave={(entry, idx, act) => void saveSuggestion(entry, idx, act)}
                />
              ))}
            </ul>
          )}

          <UnknownFieldsBox fields={extraction.view.unknownFields} />
          <ExtractionTechnicalDetails extraction={extraction.view} correlationId={lastCid} />
        </>
      )}
    </section>
  );
}
