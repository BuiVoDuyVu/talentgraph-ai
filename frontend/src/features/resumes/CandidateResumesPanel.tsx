import { useCallback, useEffect, useRef, useState, type ChangeEvent, type FormEvent } from "react";
import { AlertBanner } from "../../components/ui/AlertBanner";
import { Button } from "../../components/ui/Button";
import { Card } from "../../components/ui/Card";
import { StatusBadge } from "../../components/ui/StatusBadge";
import {
  ApiFailure,
  type CleanupReceipt,
  type FactResult,
  type Page,
  type ProcessingView,
  type ResumeView,
  type ScreeningView,
} from "../../lib/api";
import { useAuth } from "../auth/AuthProvider";
import { EvidenceInspectorPanel } from "./EvidenceInspectorPanel";

const MAX_UPLOAD_BYTES = 10_485_760;

function mintUuid(): string {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return crypto.randomUUID();
  }
  const bytes = new Uint8Array(16);
  crypto.getRandomValues(bytes);
  bytes[6] = ((bytes[6] ?? 0) & 0x0f) | 0x40;
  bytes[8] = ((bytes[8] ?? 0) & 0x3f) | 0x80;
  const hex = Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

function formatBytes(size: number): string {
  if (!Number.isFinite(size) || size < 0) return "0 B";
  if (size < 1024) return `${size} B`;
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`;
  return `${(size / (1024 * 1024)).toFixed(2)} MB`;
}

function mediaLabel(mediaType: ResumeView["mediaType"]): string {
  return mediaType === "application/pdf" ? "PDF" : "DOCX";
}

interface CandidateResumesPanelProps {
  profileId: string;
  profileRevision?: number;
  onFactSaved?: (result: FactResult, etag: string | null) => void;
  onReloadProfile?: () => Promise<void>;
  onCorrelationId?: (cid: string | null) => void;
  onResumeDeleted?: (receipt: CleanupReceipt) => void;
}

export function CandidateResumesPanel({
  profileId,
  profileRevision = 0,
  onFactSaved,
  onReloadProfile,
  onCorrelationId,
  onResumeDeleted,
}: CandidateResumesPanelProps) {
  const { authedFetchWithMeta } = useAuth();
  const [resumes, setResumes] = useState<ResumeView[]>([]);
  const [loading, setLoading] = useState(true);
  const [nextCursor, setNextCursor] = useState<string | null>(null);
  const [hasPrior, setHasPrior] = useState(false);
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [confirmedSynthetic, setConfirmedSynthetic] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [checkingJobId, setCheckingJobId] = useState<string | null>(null);
  const [inspectingScreeningId, setInspectingScreeningId] = useState<string | null>(null);
  const [activeEvidenceResumeId, setActiveEvidenceResumeId] = useState<string | null>(null);
  const [deletingResumeId, setDeletingResumeId] = useState<string | null>(null);
  const [jobStatuses, setJobStatuses] = useState<Record<string, ProcessingView>>({});
  const [screenings, setScreenings] = useState<Record<string, ScreeningView>>({});
  const [fieldErrors, setFieldErrors] = useState<{ file?: string; syntheticFixture?: string }>({});
  const [notice, setNotice] = useState("");
  const [error, setError] = useState("");

  const listSeqRef = useRef(0);
  const statusSeqRef = useRef(0);
  const screeningSeqRef = useRef(0);
  const uploadIntentKeyRef = useRef<string | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const evidenceTriggerRef = useRef<HTMLButtonElement | null>(null);
  const onCidRef = useRef(onCorrelationId);
  onCidRef.current = onCorrelationId;
  const onDeletedRef = useRef(onResumeDeleted);
  onDeletedRef.current = onResumeDeleted;

  const loadResumes = useCallback(
    async (cursor?: string) => {
      const seq = ++listSeqRef.current;
      statusSeqRef.current++;
      screeningSeqRef.current++;
      setCheckingJobId(null);
      setInspectingScreeningId(null);
      setLoading(true);
      setError("");
      try {
        const qs = new URLSearchParams({ limit: "20" });
        if (cursor) qs.set("cursor", cursor);
        const { data, correlationId } = await authedFetchWithMeta<Page<ResumeView>>(
          `resumes?${qs.toString()}`,
          {
            method: "GET",
          },
        );
        if (seq !== listSeqRef.current) return;
        if (correlationId) onCidRef.current?.(correlationId);
        const nextResumes = Array.isArray(data?.items) ? data.items : [];
        setResumes(nextResumes);
        setActiveEvidenceResumeId((prev) =>
          prev && nextResumes.some((item) => item.resumeId === prev) ? prev : null,
        );
        setNextCursor(data?.page?.nextCursor ?? null);
        setHasPrior(Boolean(cursor));
      } catch (failure) {
        if (seq !== listSeqRef.current) return;
        const res = failure instanceof ApiFailure ? failure : null;
        if (res?.correlationId) onCidRef.current?.(res.correlationId);
        setError("Could not load uploaded resumes. Try again.");
      } finally {
        if (seq === listSeqRef.current) setLoading(false);
      }
    },
    [authedFetchWithMeta],
  );

  useEffect(() => {
    setScreenings({});
    setJobStatuses({});
    setActiveEvidenceResumeId(null);
    void loadResumes();
  }, [loadResumes, profileId]);

  function handleFileChange(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0] ?? null;
    setSelectedFile(file);
    uploadIntentKeyRef.current = file ? mintUuid() : null;
    setFieldErrors((prev) => ({ ...prev, file: undefined }));
    setError("");
    setNotice("");
  }

  async function handleUpload(event: FormEvent) {
    event.preventDefault();
    const nextFieldErrors: { file?: string; syntheticFixture?: string } = {};
    if (!selectedFile) {
      nextFieldErrors.file = "Choose a synthetic PDF or DOCX resume fixture first.";
    } else if (selectedFile.size === 0) {
      nextFieldErrors.file = "The selected file is empty. Choose a valid synthetic PDF or DOCX fixture.";
    } else if (selectedFile.size > MAX_UPLOAD_BYTES) {
      nextFieldErrors.file = "File exceeds the 10 MiB upload limit.";
    }
    if (!confirmedSynthetic) {
      nextFieldErrors.syntheticFixture =
        "Confirm that this file is a synthetic fixture with no real personal data.";
    }
    if (nextFieldErrors.file || nextFieldErrors.syntheticFixture) {
      setFieldErrors(nextFieldErrors);
      setError(nextFieldErrors.file ?? nextFieldErrors.syntheticFixture ?? "");
      return;
    }
    const intentKey = uploadIntentKeyRef.current ?? mintUuid();
    uploadIntentKeyRef.current = intentKey;

    setUploading(true);
    setFieldErrors({});
    setError("");
    setNotice("");
    try {
      const form = new FormData();
      form.append("syntheticFixture", "true");
      form.append("file", selectedFile!);
      const { data, correlationId } = await authedFetchWithMeta<ResumeView>("resumes", {
        method: "POST",
        idempotencyKey: intentKey,
        body: form,
      });
      if (correlationId) onCidRef.current?.(correlationId);
      uploadIntentKeyRef.current = null;
      setSelectedFile(null);
      setConfirmedSynthetic(false);
      if (fileInputRef.current) fileInputRef.current.value = "";
      setNotice(`Synthetic resume accepted for processing (${data.state}).`);
      await loadResumes();
    } catch (failure) {
      const res = failure instanceof ApiFailure ? failure : null;
      if (res?.correlationId) onCidRef.current?.(res.correlationId);
      const retryable =
        !res || res.status === 0 || res.status === 429 || res.status >= 500 || Boolean(res.detail?.retryable);
      if (!retryable) {
        uploadIntentKeyRef.current = mintUuid();
      }
      const mapped: { file?: string; syntheticFixture?: string } = {};
      for (const fe of res?.detail?.fieldErrors ?? []) {
        if (fe.field === "file")
          mapped.file = "Ensure the file is an unmodified verified synthetic PDF or DOCX fixture.";
        if (fe.field === "syntheticFixture")
          mapped.syntheticFixture = "Confirm that this file is a synthetic fixture.";
      }
      if (res?.status === 413 || res?.detail?.errorCode === "OVERSIZED") {
        mapped.file = "File exceeds the 10 MiB upload limit.";
        setFieldErrors(mapped);
        setError(mapped.file);
      } else if (res?.status === 415 || res?.detail?.errorCode === "UNSUPPORTED_MEDIA") {
        mapped.file =
          "Only text-based PDF (.pdf) and DOCX (.docx) files with matching headers are supported.";
        setFieldErrors(mapped);
        setError(mapped.file);
      } else if (res?.status === 409 && res.detail?.errorCode === "INTENT_CONFLICT") {
        setFieldErrors(mapped);
        setError(
          "A different file was already uploaded with this intent key. Select the file again to start a new upload.",
        );
      } else if (res?.status === 429) {
        const wait = res.retryAfter ? ` Retry after ${res.retryAfter}s.` : "";
        setError(`Upload rate limit reached.${wait}`);
      } else if (res?.status === 422) {
        setFieldErrors(
          mapped.file || mapped.syntheticFixture
            ? mapped
            : { file: "Ensure the file is an unmodified verified synthetic PDF or DOCX fixture." },
        );
        setError("Upload rejected. Ensure the file is an unmodified verified synthetic PDF or DOCX fixture.");
      } else if (res?.status === 403) {
        setError("Uploads are disabled in read-only demo mode.");
      } else {
        setError("Upload could not be completed. Retry to reuse the same upload intent safely.");
      }
    } finally {
      setUploading(false);
    }
  }

  async function checkProcessingStatus(jobId: string) {
    const seq = ++statusSeqRef.current;
    setCheckingJobId(jobId);
    setError("");
    try {
      const { data, correlationId } = await authedFetchWithMeta<ProcessingView>(
        `processing-jobs/${encodeURIComponent(jobId)}`,
        { method: "GET" },
      );
      if (seq !== statusSeqRef.current) return;
      if (correlationId) onCidRef.current?.(correlationId);
      setJobStatuses((prev) => ({ ...prev, [jobId]: data }));
      setResumes((prev) => prev.map((r) => (r.processingJobId === jobId ? { ...r, state: data.state } : r)));
    } catch (failure) {
      if (seq !== statusSeqRef.current) return;
      const res = failure instanceof ApiFailure ? failure : null;
      if (res?.correlationId) onCidRef.current?.(res.correlationId);
      setError(
        res?.status === 404
          ? "That resume or processing job is no longer available."
          : "Could not refresh processing status. Try again.",
      );
    } finally {
      if (seq === statusSeqRef.current) setCheckingJobId(null);
    }
  }

  async function inspectScreening(resumeId: string) {
    const seq = ++screeningSeqRef.current;
    setInspectingScreeningId(resumeId);
    setError("");
    try {
      const { data, correlationId } = await authedFetchWithMeta<ScreeningView>(
        `resumes/${encodeURIComponent(resumeId)}/screening`,
        { method: "GET" },
      );
      if (seq !== screeningSeqRef.current) return;
      if (correlationId) onCidRef.current?.(correlationId);
      setScreenings((prev) => ({ ...prev, [resumeId]: data }));
      setResumes((prev) =>
        prev.map((r) =>
          r.resumeId === resumeId
            ? { ...r, processingJobId: data.processingJobId, screeningStatus: data.screeningStatus }
            : r,
        ),
      );
    } catch (failure) {
      if (seq !== screeningSeqRef.current) return;
      const res = failure instanceof ApiFailure ? failure : null;
      if (res?.correlationId) onCidRef.current?.(res.correlationId);
      setError(
        res?.status === 404
          ? "Screening details for that resume are no longer available."
          : "Could not load Stage 1 screening details. Try again.",
      );
    } finally {
      if (seq === screeningSeqRef.current) setInspectingScreeningId(null);
    }
  }

  function focusRevisedUpload() {
    fileInputRef.current?.focus();
    setNotice("Select a revised text-based synthetic PDF or DOCX fixture above to resubmit.");
  }

  async function deleteResume(resumeId: string) {
    setDeletingResumeId(resumeId);
    setError("");
    setNotice("");
    try {
      const { data: receipt, correlationId } = await authedFetchWithMeta<CleanupReceipt>(
        `resumes/${encodeURIComponent(resumeId)}`,
        { method: "DELETE" },
      );
      if (correlationId) onCidRef.current?.(correlationId);
      setNotice(
        `Resume deletion requested (receipt ${receipt.state}). Independent owner-authored facts are preserved.`,
      );
      setActiveEvidenceResumeId((prev) => (prev === resumeId ? null : prev));
      onDeletedRef.current?.(receipt);
      await loadResumes();
    } catch (failure) {
      const res = failure instanceof ApiFailure ? failure : null;
      if (res?.correlationId) onCidRef.current?.(res.correlationId);
      setError(
        res?.status === 404
          ? "Resume not found or already revoked."
          : "Could not request resume deletion. Try again.",
      );
    } finally {
      setDeletingResumeId(null);
    }
  }

  const busyAny = uploading || deletingResumeId !== null;
  const navDisabled = loading || busyAny || checkingJobId !== null || inspectingScreeningId !== null;

  return (
    <Card id="cand-resumes" aria-busy={loading || uploading || deletingResumeId !== null}>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h2>Synthetic CV &amp; processing (C3)</h2>
          <p className="mt-1 text-sm text-text-secondary">
            Upload a verified synthetic PDF or DOCX fixture (max 10 MiB). Raw files are stored privately and
            never exposed for download.
          </p>
        </div>
        <Button variant="secondary" disabled={navDisabled} onClick={() => void loadResumes()}>
          Refresh resumes
        </Button>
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
        onSubmit={handleUpload}
        noValidate
        className="mt-4 grid max-w-xl gap-3 rounded-r-md border border-border bg-surface-subtle p-4"
      >
        <label htmlFor="resume-file-input" className="text-sm font-medium">
          Synthetic PDF or DOCX fixture
        </label>
        <input
          ref={fileInputRef}
          id="resume-file-input"
          type="file"
          accept=".pdf,.docx,application/pdf,application/vnd.openxmlformats-officedocument.wordprocessingml.document"
          aria-invalid={Boolean(fieldErrors.file)}
          aria-describedby={fieldErrors.file ? "err-resume-file" : undefined}
          disabled={busyAny}
          onChange={handleFileChange}
          className="min-h-11 max-w-full rounded-r-sm border border-border-strong bg-surface p-2 text-sm"
        />
        {fieldErrors.file && (
          <p id="err-resume-file" className="text-sm text-error-text">
            {fieldErrors.file}
          </p>
        )}
        <label className="flex min-h-11 items-center gap-2 text-sm">
          <input
            type="checkbox"
            checked={confirmedSynthetic}
            aria-invalid={Boolean(fieldErrors.syntheticFixture)}
            aria-describedby={fieldErrors.syntheticFixture ? "err-resume-synthetic" : undefined}
            disabled={busyAny}
            onChange={(e) => {
              setConfirmedSynthetic(e.target.checked);
              if (e.target.checked) setFieldErrors((prev) => ({ ...prev, syntheticFixture: undefined }));
            }}
          />
          <span>I confirm this upload is a synthetic fixture with zero real personal data.</span>
        </label>
        {fieldErrors.syntheticFixture && (
          <p id="err-resume-synthetic" className="text-sm text-error-text">
            {fieldErrors.syntheticFixture}
          </p>
        )}
        <div>
          <Button type="submit" loading={uploading} disabled={busyAny}>
            Upload synthetic resume
          </Button>
        </div>
      </form>

      <div className="mt-5">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="text-base font-semibold">Uploaded resumes</h3>
          <div className="flex flex-wrap items-center gap-2">
            {hasPrior && (
              <Button variant="secondary" disabled={navDisabled} onClick={() => void loadResumes()}>
                First page
              </Button>
            )}
            {nextCursor && (
              <Button variant="secondary" disabled={navDisabled} onClick={() => void loadResumes(nextCursor)}>
                Next page
              </Button>
            )}
          </div>
        </div>

        {loading ? (
          <p role="status" className="mt-3 text-sm text-text-secondary">
            Loading uploaded resumes…
          </p>
        ) : resumes.length === 0 ? (
          <p className="mt-3 text-sm text-text-secondary">No synthetic resumes uploaded yet.</p>
        ) : (
          <ul className="mt-3 grid gap-3">
            {resumes.map((resume) => {
              const statusDetail = jobStatuses[resume.processingJobId];
              const screening = screenings[resume.resumeId];
              const activeScreeningStatus = screening?.screeningStatus ?? resume.screeningStatus ?? null;
              const needsResubmission =
                activeScreeningStatus === "INVALID_FILE" ||
                activeScreeningStatus === "NEEDS_REVIEW" ||
                activeScreeningStatus === "SUSPECTED_SPAM" ||
                activeScreeningStatus === "QUARANTINED" ||
                activeScreeningStatus === "PROCESSING_FAILED";
              return (
                <li
                  key={resume.resumeId}
                  className="grid min-w-0 gap-2 rounded-r-sm border border-border p-3"
                >
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="min-w-0">
                      <p className="font-medium">
                        {mediaLabel(resume.mediaType)} · {formatBytes(resume.byteSize)}
                      </p>
                      <p className="break-all font-mono text-xs text-text-secondary">
                        Resume: {resume.resumeId} · Uploaded {resume.uploadedAt}
                      </p>
                    </div>
                    <div className="flex flex-wrap items-center gap-2">
                      <StatusBadge status={resume.state} />
                      {activeScreeningStatus && <StatusBadge status={activeScreeningStatus} />}
                    </div>
                  </div>
                  {statusDetail && (
                    <p className="min-w-0 text-xs text-text-secondary">
                      Job attempts: {statusDetail.attemptCount}
                      {statusDetail.failureCode === "SCAN_ONLY_UNSUPPORTED"
                        ? " · Scan-only PDF is unsupported without OCR. Upload a text-based synthetic fixture."
                        : statusDetail.failureCode
                          ? ` · Reason: ${statusDetail.failureCode}`
                          : ""}
                    </p>
                  )}
                  {screening && (
                    <div className="grid gap-2 rounded-r-sm border border-border bg-surface-subtle p-3 text-xs">
                      <p className="text-text-primary">{screening.evidenceSummary}</p>
                      <div className="flex flex-wrap items-center gap-3 text-text-secondary">
                        {screening.qualityScore !== null && (
                          <span>
                            Document readability score (not hiring score):{" "}
                            <strong className="font-mono text-text-primary">
                              {screening.qualityScore} / 100
                            </strong>
                          </span>
                        )}
                        <span>
                          Stage 2 eligible: <strong>{screening.stage2Eligible ? "Yes" : "No"}</strong>
                        </span>
                        <span>
                          Rule: <span className="font-mono">{screening.ruleVersion}</span>
                        </span>
                      </div>
                      {screening.screeningStatus === "DUPLICATE" && (
                        <p className="text-text-secondary">
                          Prior valid extraction under your profile
                          {screening.duplicateOfResumeId
                            ? ` (resume ${screening.duplicateOfResumeId.slice(0, 8)}…)`
                            : ""}{" "}
                          is reused with zero redundant AI spend (duplicates are never treated as misconduct).
                        </p>
                      )}
                      {screening.reasonCodes.length > 0 && (
                        <ul className="flex flex-wrap gap-1.5" aria-label="Screening reason codes">
                          {screening.reasonCodes.map((code) => (
                            <li
                              key={code}
                              className="rounded-r-sm border border-border bg-surface px-2 py-0.5 font-mono text-xs text-text-secondary"
                            >
                              {code}
                            </li>
                          ))}
                        </ul>
                      )}
                    </div>
                  )}
                  <div className="flex flex-wrap items-center gap-2">
                    <Button
                      variant="secondary"
                      loading={checkingJobId === resume.processingJobId}
                      disabled={busyAny || checkingJobId !== null || inspectingScreeningId !== null}
                      aria-label={`Check status for resume ${resume.resumeId}`}
                      onClick={() => void checkProcessingStatus(resume.processingJobId)}
                    >
                      Check status
                    </Button>
                    <Button
                      variant="secondary"
                      loading={inspectingScreeningId === resume.resumeId}
                      disabled={busyAny || checkingJobId !== null || inspectingScreeningId !== null}
                      aria-label={`Inspect Stage 1 screening for resume ${resume.resumeId}`}
                      onClick={() => void inspectScreening(resume.resumeId)}
                    >
                      Inspect screening
                    </Button>
                    <Button
                      variant="secondary"
                      disabled={busyAny}
                      aria-expanded={activeEvidenceResumeId === resume.resumeId}
                      aria-controls={
                        activeEvidenceResumeId === resume.resumeId ? "cand-evidence-inspector" : undefined
                      }
                      aria-label={`Inspect Stage 2 evidence for resume ${resume.resumeId}`}
                      onClick={(event) => {
                        evidenceTriggerRef.current = event.currentTarget;
                        setActiveEvidenceResumeId((prev) =>
                          prev === resume.resumeId ? null : resume.resumeId,
                        );
                      }}
                    >
                      Inspect evidence
                    </Button>
                    {needsResubmission && (
                      <Button
                        variant="primary"
                        disabled={busyAny}
                        aria-label={`Upload revised synthetic CV for resume ${resume.resumeId}`}
                        onClick={focusRevisedUpload}
                      >
                        Upload revised synthetic CV
                      </Button>
                    )}
                    <Button
                      variant="destructive"
                      loading={deletingResumeId === resume.resumeId}
                      disabled={busyAny || checkingJobId !== null || inspectingScreeningId !== null}
                      aria-label={`Delete resume ${resume.resumeId}`}
                      onClick={() => void deleteResume(resume.resumeId)}
                    >
                      Delete resume
                    </Button>
                  </div>
                </li>
              );
            })}
          </ul>
        )}
      </div>

      {activeEvidenceResumeId && (
        <EvidenceInspectorPanel
          resumeId={activeEvidenceResumeId}
          profileRevision={profileRevision}
          onFactSaved={(result, etag) => onFactSaved?.(result, etag)}
          onReloadProfile={async () => {
            if (onReloadProfile) await onReloadProfile();
          }}
          onRequestRevisedUpload={focusRevisedUpload}
          onClose={() => {
            setActiveEvidenceResumeId(null);
            evidenceTriggerRef.current?.focus();
          }}
          onCorrelationId={onCorrelationId}
        />
      )}
    </Card>
  );
}
