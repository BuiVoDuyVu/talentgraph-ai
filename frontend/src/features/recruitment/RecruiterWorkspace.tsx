import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { AlertBanner } from "../../components/ui/AlertBanner";
import { Button } from "../../components/ui/Button";
import { Card } from "../../components/ui/Card";
import { StatusBadge } from "../../components/ui/StatusBadge";
import { TechnicalDetailsDrawer } from "../../components/ui/TechnicalDetailsDrawer";
import {
  ApiFailure,
  type CompanyView,
  type EmploymentType,
  type ExperienceBand,
  type JobRequirement,
  type JobScreeningSummary,
  type JobView,
  type Page,
  type RequirementPriority,
} from "../../lib/api";
import { useAuth } from "../auth/AuthProvider";
import { RecruiterProfileSearchPanel } from "../discovery/RecruiterProfileSearchPanel";
import { RecruiterPipelinePanel } from "./RecruiterPipelinePanel";
import { RecruiterShortlistPanel } from "./RecruiterShortlistPanel";

const BANDS: ExperienceBand[] = ["ENTRY", "MID", "SENIOR"];
const TYPES: EmploymentType[] = ["INTERN", "FULL_TIME", "PART_TIME", "CONTRACT"];

type ReqDraft = {
  canonicalSkillId: string;
  taxonomyVersion: string;
  priority: RequirementPriority;
  minimumLevel: string;
};

function emptyReq(): ReqDraft {
  return { canonicalSkillId: "", taxonomyVersion: "v1", priority: "REQUIRED", minimumLevel: "" };
}

function mapFieldErrors(
  failure: ApiFailure | null,
  prefix: "create" | "edit" | "job",
): Record<string, string> {
  const out: Record<string, string> = {};
  for (const item of failure?.detail?.fieldErrors ?? []) {
    out[`${prefix}.${item.field}`] = "Check this value and try again.";
  }
  return out;
}

export function RecruiterWorkspace() {
  const { actor, authedFetchWithMeta } = useAuth();
  const [companies, setCompanies] = useState<CompanyView[]>([]);
  const [companyCursor, setCompanyCursor] = useState<string | null>(null);
  const [companyHasPrior, setCompanyHasPrior] = useState(false);
  const [selectedCompanyId, setSelectedCompanyId] = useState<string | null>(null);
  const selectedCompanyRef = useRef<string | null>(null);
  selectedCompanyRef.current = selectedCompanyId;

  const [jobs, setJobs] = useState<JobView[]>([]);
  const [jobCursor, setJobCursor] = useState<string | null>(null);
  const [jobHasPrior, setJobHasPrior] = useState(false);
  const [jobsLoading, setJobsLoading] = useState(false);
  const [screeningSummaries, setScreeningSummaries] = useState<Record<string, JobScreeningSummary>>({});
  const [loadingSummaryJobId, setLoadingSummaryJobId] = useState<string | null>(null);
  const jobsSeqRef = useRef(0);
  const summarySeqRef = useRef(0);

  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [conflictScope, setConflictScope] = useState<"company" | "job" | null>(null);
  const [notice, setNotice] = useState("");
  const [error, setError] = useState("");
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [correlationId, setCorrelationId] = useState<string | null>(null);

  const [companyName, setCompanyName] = useState("");
  const [companyDesc, setCompanyDesc] = useState("");
  const [editCompanyName, setEditCompanyName] = useState("");
  const [editCompanyDesc, setEditCompanyDesc] = useState("");

  const [editingJobId, setEditingJobId] = useState<string | null>(null);
  const [editingJobRevision, setEditingJobRevision] = useState<number>(0);
  const [jobTitle, setJobTitle] = useState("");
  const [jobDesc, setJobDesc] = useState("");
  const [jobReqText, setJobReqText] = useState("");
  const [jobLocation, setJobLocation] = useState("Ho Chi Minh City");
  const [jobType, setJobType] = useState<EmploymentType>("INTERN");
  const [jobBand, setJobBand] = useState<ExperienceBand>("ENTRY");
  const [reqDrafts, setReqDrafts] = useState<ReqDraft[]>([]);
  const [shortlistRefreshToken, setShortlistRefreshToken] = useState(0);

  const handleProfileShortlisted = useCallback(() => {
    setShortlistRefreshToken((n) => n + 1);
  }, []);

  const selectedCompany = companies.find((c) => c.companyId === selectedCompanyId) ?? null;

  const handleChildCorrelationId = useCallback((cid: string | null) => {
    if (cid) setCorrelationId(cid);
  }, []);

  const syncCompanyEditForm = useCallback((company: CompanyView | null) => {
    setEditCompanyName(company?.name ?? "");
    setEditCompanyDesc(company?.description ?? "");
  }, []);

  const resetJobForm = useCallback(() => {
    setEditingJobId(null);
    setEditingJobRevision(0);
    setJobTitle("");
    setJobDesc("");
    setJobReqText("");
    setJobLocation("Ho Chi Minh City");
    setJobType("INTERN");
    setJobBand("ENTRY");
    setReqDrafts([]);
  }, []);

  const loadJobs = useCallback(
    async (companyId: string, cursor?: string) => {
      const seq = ++jobsSeqRef.current;
      setJobsLoading(true);
      try {
        const qs = new URLSearchParams({ limit: "20" });
        if (cursor) qs.set("cursor", cursor);
        const { data: page, correlationId: cid } = await authedFetchWithMeta<Page<JobView>>(
          `companies/${companyId}/jobs?${qs.toString()}`,
        );
        if (seq !== jobsSeqRef.current) return;
        setCorrelationId(cid);
        setJobs(Array.isArray(page?.items) ? page.items : []);
        setJobCursor(page?.page?.nextCursor ?? null);
        setJobHasPrior(Boolean(cursor));
      } catch (failure) {
        if (seq !== jobsSeqRef.current) return;
        const res = failure instanceof ApiFailure ? failure : null;
        setCorrelationId(res?.correlationId ?? null);
        setError("Could not load company jobs.");
      } finally {
        if (seq === jobsSeqRef.current) setJobsLoading(false);
      }
    },
    [authedFetchWithMeta],
  );

  const loadCompanies = useCallback(
    async (cursor?: string, preferredId?: string | null) => {
      setLoading(true);
      setError("");
      setConflictScope(null);
      setCorrelationId(null);
      try {
        const qs = new URLSearchParams({ limit: "20" });
        if (cursor) qs.set("cursor", cursor);
        const { data: page, correlationId: cid } = await authedFetchWithMeta<Page<CompanyView>>(
          `me/companies?${qs.toString()}`,
        );
        setCorrelationId(cid);
        const items = Array.isArray(page?.items) ? page.items : [];
        setCompanies(items);
        setCompanyCursor(page?.page?.nextCursor ?? null);
        setCompanyHasPrior(Boolean(cursor));
        const desired = preferredId !== undefined ? preferredId : selectedCompanyRef.current;
        const chosen = items.find((c) => c.companyId === desired) ?? items[0] ?? null;
        const switching = (chosen?.companyId ?? null) !== selectedCompanyRef.current;
        setSelectedCompanyId(chosen?.companyId ?? null);
        syncCompanyEditForm(chosen);
        if (chosen) {
          if (switching) {
            summarySeqRef.current++;
            setScreeningSummaries({});
            setLoadingSummaryJobId(null);
            setJobs([]);
            setJobCursor(null);
            setJobHasPrior(false);
          }
          await loadJobs(chosen.companyId);
        } else {
          jobsSeqRef.current++;
          summarySeqRef.current++;
          setScreeningSummaries({});
          setLoadingSummaryJobId(null);
          setJobsLoading(false);
          setJobs([]);
          setJobCursor(null);
          setJobHasPrior(false);
        }
      } catch (failure) {
        const res = failure instanceof ApiFailure ? failure : null;
        setCorrelationId(res?.correlationId ?? null);
        setError("Could not load your companies.");
      } finally {
        setLoading(false);
      }
    },
    [authedFetchWithMeta, loadJobs, syncCompanyEditForm],
  );

  useEffect(() => {
    void loadCompanies();
    return () => {
      jobsSeqRef.current++;
      summarySeqRef.current++;
    };
  }, [loadCompanies]);

  function selectCompany(company: CompanyView) {
    summarySeqRef.current++;
    setScreeningSummaries({});
    setLoadingSummaryJobId(null);
    setSelectedCompanyId(company.companyId);
    setShortlistRefreshToken(0);
    syncCompanyEditForm(company);
    resetJobForm();
    setJobs([]);
    setJobCursor(null);
    setJobHasPrior(false);
    setConflictScope(null);
    setError("");
    setFieldErrors({});
    void loadJobs(company.companyId);
  }

  async function loadJobScreeningSummary(companyId: string, jobId: string) {
    const seq = ++summarySeqRef.current;
    setLoadingSummaryJobId(jobId);
    setError("");
    try {
      const { data, correlationId: cid } = await authedFetchWithMeta<JobScreeningSummary>(
        `companies/${companyId}/jobs/${jobId}/screening-summary`,
      );
      if (seq !== summarySeqRef.current || companyId !== selectedCompanyRef.current) return;
      if (cid) setCorrelationId(cid);
      setScreeningSummaries((prev) => ({ ...prev, [jobId]: data }));
    } catch (failure) {
      if (seq !== summarySeqRef.current || companyId !== selectedCompanyRef.current) return;
      const res = failure instanceof ApiFailure ? failure : null;
      if (res?.correlationId) setCorrelationId(res.correlationId);
      setError("Could not load Stage 1 screening summary for this job.");
    } finally {
      if (seq === summarySeqRef.current) setLoadingSummaryJobId(null);
    }
  }

  async function createCompany(event: FormEvent) {
    event.preventDefault();
    const errs: Record<string, string> = {};
    if (!companyName.trim()) errs["create.name"] = "Enter a company name.";
    if (!companyDesc.trim()) errs["create.description"] = "Enter a company description.";
    if (Object.keys(errs).length > 0) {
      setFieldErrors(errs);
      return;
    }
    setBusy(true);
    setError("");
    setNotice("");
    setFieldErrors({});
    setConflictScope(null);
    try {
      const { data: created, correlationId: cid } = await authedFetchWithMeta<CompanyView>("companies", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ name: companyName.trim(), description: companyDesc.trim() }),
      });
      setCorrelationId(cid);
      setCompanyName("");
      setCompanyDesc("");
      setCompanies((prev) => [...prev, created]);
      jobsSeqRef.current++;
      summarySeqRef.current++;
      setScreeningSummaries({});
      setLoadingSummaryJobId(null);
      setJobsLoading(false);
      setSelectedCompanyId(created.companyId);
      syncCompanyEditForm(created);
      resetJobForm();
      setJobs([]);
      setJobCursor(null);
      setJobHasPrior(false);
      setNotice("Fictional company created with active recruiter membership.");
    } catch (failure) {
      const res = failure instanceof ApiFailure ? failure : null;
      setCorrelationId(res?.correlationId ?? null);
      setFieldErrors(mapFieldErrors(res, "create"));
      setError(res?.status === 422 ? "Check company name and description." : "Could not create company.");
    } finally {
      setBusy(false);
    }
  }

  async function saveCompanyEdit(event: FormEvent) {
    event.preventDefault();
    if (!selectedCompany) return;
    const errs: Record<string, string> = {};
    if (!editCompanyName.trim()) errs["edit.name"] = "Enter a company name.";
    if (!editCompanyDesc.trim()) errs["edit.description"] = "Enter a company description.";
    if (Object.keys(errs).length > 0) {
      setFieldErrors(errs);
      return;
    }
    setBusy(true);
    setError("");
    setNotice("");
    setFieldErrors({});
    setConflictScope(null);
    try {
      const { data: updated, correlationId: cid } = await authedFetchWithMeta<CompanyView>(
        `companies/${selectedCompany.companyId}`,
        {
          method: "PATCH",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            expectedRevision: selectedCompany.revision,
            name: editCompanyName.trim(),
            description: editCompanyDesc.trim(),
          }),
        },
      );
      setCorrelationId(cid);
      setCompanies((prev) => prev.map((c) => (c.companyId === updated.companyId ? updated : c)));
      syncCompanyEditForm(updated);
      setNotice("Company profile updated.");
    } catch (failure) {
      const res = failure instanceof ApiFailure ? failure : null;
      setCorrelationId(res?.correlationId ?? null);
      setFieldErrors(mapFieldErrors(res, "edit"));
      if (res?.status === 409) {
        setConflictScope("company");
        setError("Company revision conflict. Reload companies before retrying.");
      } else {
        setError(
          res?.status === 422 ? "Provide at least one changed valid field." : "Could not update company.",
        );
      }
    } finally {
      setBusy(false);
    }
  }

  function startEditingJob(job: JobView) {
    setEditingJobId(job.jobId);
    setEditingJobRevision(job.rowRevision);
    setJobTitle(job.title);
    setJobDesc(job.description);
    setJobReqText(job.requirementsText);
    setJobLocation(job.location);
    setJobType(job.employmentType);
    setJobBand(job.experienceBand);
    setReqDrafts(
      job.requirements.map((r) => ({
        canonicalSkillId: r.canonicalSkillId,
        taxonomyVersion: r.taxonomyVersion,
        priority: r.priority,
        minimumLevel: r.minimumLevel ?? "",
      })),
    );
    setFieldErrors({});
    setError("");
    setNotice("");
    setConflictScope(null);
  }

  async function submitJob(event: FormEvent) {
    event.preventDefault();
    if (!selectedCompanyId) return;
    const errs: Record<string, string> = {};
    if (!jobTitle.trim()) errs["job.title"] = "Enter a job title.";
    if (!jobDesc.trim()) errs["job.description"] = "Enter a job description.";
    if (!jobReqText.trim()) errs["job.requirementsText"] = "Enter a requirements summary.";
    if (!jobLocation.trim()) errs["job.location"] = "Enter a location.";
    if (Object.keys(errs).length > 0) {
      setFieldErrors(errs);
      return;
    }

    const requirements: JobRequirement[] = reqDrafts
      .filter((r) => r.canonicalSkillId.trim().length > 0)
      .map((r) => {
        const entry: JobRequirement = {
          canonicalSkillId: r.canonicalSkillId.trim(),
          taxonomyVersion: r.taxonomyVersion.trim() || "v1",
          priority: r.priority,
        };
        if (r.minimumLevel.trim()) entry.minimumLevel = r.minimumLevel.trim();
        return entry;
      });

    setBusy(true);
    setError("");
    setNotice("");
    setFieldErrors({});
    setConflictScope(null);
    try {
      const payload: Record<string, unknown> = {
        title: jobTitle.trim(),
        description: jobDesc.trim(),
        requirementsText: jobReqText.trim(),
        requirements,
        location: jobLocation.trim(),
        employmentType: jobType,
        experienceBand: jobBand,
      };
      if (editingJobId) {
        payload.expectedRevision = editingJobRevision;
        const { data: updated, correlationId: cid } = await authedFetchWithMeta<JobView>(
          `companies/${selectedCompanyId}/jobs/${editingJobId}`,
          { method: "PUT", headers: { "Content-Type": "application/json" }, body: JSON.stringify(payload) },
        );
        setCorrelationId(cid);
        setJobs((prev) => prev.map((j) => (j.jobId === updated.jobId ? updated : j)));
        resetJobForm();
        setNotice("Job updated and returned to DRAFT. Fresh admin clearance is required before publishing.");
      } else {
        const { data: created, correlationId: cid } = await authedFetchWithMeta<JobView>(
          `companies/${selectedCompanyId}/jobs`,
          { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(payload) },
        );
        setCorrelationId(cid);
        setJobs((prev) => [...prev, created]);
        resetJobForm();
        setNotice("Draft job created. Request admin clearance before publishing.");
      }
    } catch (failure) {
      const res = failure instanceof ApiFailure ? failure : null;
      setCorrelationId(res?.correlationId ?? null);
      setFieldErrors(mapFieldErrors(res, "job"));
      if (res?.status === 409 && res.detail?.errorCode === "REVISION_CONFLICT") {
        setConflictScope("job");
        setError("Job revision conflict. Reload jobs before saving again.");
      } else if (res?.status === 409) {
        setError("Closed jobs cannot be edited.");
      } else {
        setError(
          res?.status === 422
            ? "Check job fields and structured skill UUIDs (no duplicate skills)."
            : "Could not save job.",
        );
      }
    } finally {
      setBusy(false);
    }
  }

  async function transitionJob(job: JobView, action: "publish" | "close") {
    if (!selectedCompanyId) return;
    setBusy(true);
    setError("");
    setNotice("");
    setConflictScope(null);
    try {
      const { data: updated, correlationId: cid } = await authedFetchWithMeta<JobView>(
        `companies/${selectedCompanyId}/jobs/${job.jobId}/${action}`,
        {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ expectedRevision: job.rowRevision }),
        },
      );
      setCorrelationId(cid);
      setJobs((prev) => prev.map((j) => (j.jobId === job.jobId ? updated : j)));
      setNotice(action === "publish" ? "Job published to public directory." : "Job closed permanently.");
    } catch (failure) {
      const res = failure instanceof ApiFailure ? failure : null;
      setCorrelationId(res?.correlationId ?? null);
      if (res?.status === 409 && res.detail?.errorCode === "INVALID_STATE") {
        setError(
          action === "publish"
            ? "Publishing requires current admin content clearance for this revision."
            : "Job is already closed.",
        );
      } else if (res?.status === 409) {
        setConflictScope("job");
        setError("Revision conflict. Reload jobs before retrying.");
      } else {
        setError(`Could not ${action} job.`);
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="grid gap-6">
      <h1>Recruiter workspace</h1>
      <Card>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2>Authenticated recruiter context</h2>
          {actor && <StatusBadge status={actor.role} />}
        </div>
        {actor && (
          <p className="mt-2 text-sm text-text-secondary">
            Account ID: <span className="font-mono">{actor.accountId}</span>
          </p>
        )}
      </Card>

      {notice && <AlertBanner tone="success">{notice}</AlertBanner>}
      {error && (
        <AlertBanner tone="error">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span>{error}</span>
            {conflictScope === "company" && (
              <Button
                variant="secondary"
                disabled={busy}
                onClick={() => void loadCompanies(undefined, selectedCompanyId)}
              >
                Reload companies
              </Button>
            )}
            {conflictScope === "job" && selectedCompanyId && (
              <Button
                variant="secondary"
                disabled={busy}
                onClick={() => {
                  setError("");
                  setConflictScope(null);
                  resetJobForm();
                  void loadJobs(selectedCompanyId);
                }}
              >
                Reload jobs
              </Button>
            )}
          </div>
        </AlertBanner>
      )}

      {selectedCompany && (
        <nav
          aria-label="Recruiter workspace sections"
          className="flex flex-wrap items-center justify-between gap-2 rounded-r-md border border-border bg-surface p-3 text-sm"
        >
          <div className="flex flex-wrap items-center gap-2">
            <a
              className="inline-flex min-h-11 items-center rounded-r-sm border border-border bg-surface-subtle px-3 font-medium text-violet-dark hover:bg-lavender"
              href="#rec-companies"
            >
              Companies
            </a>
            <a
              className="inline-flex min-h-11 items-center rounded-r-sm border border-border bg-surface-subtle px-3 font-medium text-violet-dark hover:bg-lavender"
              href="#rec-jobs"
            >
              {jobsLoading ? "Job listings" : `Job listings (${jobs.length}${jobCursor ? "+" : ""})`}
            </a>
            <a
              className="inline-flex min-h-11 items-center rounded-r-sm border border-border bg-surface-subtle px-3 font-medium text-violet-dark hover:bg-lavender"
              href="#rec-pipeline"
            >
              Pipeline
            </a>
            <a
              className="inline-flex min-h-11 items-center rounded-r-sm border border-border bg-surface-subtle px-3 font-medium text-violet-dark hover:bg-lavender"
              href="#rec-profile-search"
            >
              Search profiles
            </a>
            <a
              className="inline-flex min-h-11 items-center rounded-r-sm border border-border bg-surface-subtle px-3 font-medium text-violet-dark hover:bg-lavender"
              href="#rec-shortlist"
            >
              Shortlist
            </a>
          </div>
          <span className="text-xs text-text-secondary">
            Active company: <strong>{selectedCompany.name}</strong>
          </span>
        </nav>
      )}

      <Card id="rec-companies">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2>Your companies</h2>
          <div className="flex flex-wrap items-center gap-2">
            <Button
              variant="secondary"
              disabled={loading || busy}
              onClick={() => void loadCompanies(undefined, selectedCompanyId)}
            >
              Reload
            </Button>
            {companyHasPrior && (
              <Button variant="secondary" disabled={loading || busy} onClick={() => void loadCompanies()}>
                First page
              </Button>
            )}
            {companyCursor && (
              <Button
                variant="secondary"
                disabled={loading || busy}
                onClick={() => void loadCompanies(companyCursor)}
              >
                Next companies page
              </Button>
            )}
          </div>
        </div>
        {loading ? (
          <p className="mt-3" aria-busy="true">
            Loading companies…
          </p>
        ) : companies.length === 0 ? (
          <p className="mt-3 text-text-secondary">
            No active company memberships yet. Create a fictional company below.
          </p>
        ) : (
          <div className="mt-3 flex flex-wrap gap-2">
            {companies.map((c) => (
              <Button
                key={c.companyId}
                variant={selectedCompanyId === c.companyId ? "primary" : "secondary"}
                onClick={() => selectCompany(c)}
              >
                {c.name}
              </Button>
            ))}
          </div>
        )}

        {selectedCompany && (
          <form
            onSubmit={saveCompanyEdit}
            noValidate
            className="mt-5 grid max-w-xl gap-3 border-t border-border pt-4"
            aria-busy={busy}
          >
            <h3>Edit selected company</h3>
            <label htmlFor="edit-company-name">Selected company name</label>
            <input
              id="edit-company-name"
              aria-invalid={Boolean(fieldErrors["edit.name"])}
              aria-describedby={fieldErrors["edit.name"] ? "err-edit-comp-name" : undefined}
              className="rounded-r-sm border border-border-strong p-3"
              value={editCompanyName}
              onChange={(e) => setEditCompanyName(e.target.value)}
            />
            {fieldErrors["edit.name"] && (
              <p id="err-edit-comp-name" className="text-sm text-error-text">
                {fieldErrors["edit.name"]}
              </p>
            )}
            <label htmlFor="edit-company-desc">Selected company description</label>
            <textarea
              id="edit-company-desc"
              aria-invalid={Boolean(fieldErrors["edit.description"])}
              aria-describedby={fieldErrors["edit.description"] ? "err-edit-comp-desc" : undefined}
              className="rounded-r-sm border border-border-strong p-3"
              rows={2}
              value={editCompanyDesc}
              onChange={(e) => setEditCompanyDesc(e.target.value)}
            />
            {fieldErrors["edit.description"] && (
              <p id="err-edit-comp-desc" className="text-sm text-error-text">
                {fieldErrors["edit.description"]}
              </p>
            )}
            <Button type="submit" variant="secondary" loading={busy}>
              Save company details
            </Button>
          </form>
        )}

        <form
          onSubmit={createCompany}
          noValidate
          className="mt-5 grid max-w-xl gap-3 border-t border-border pt-4"
          aria-busy={busy}
        >
          <h3>Create fictional company</h3>
          <label htmlFor="company-name">Company name</label>
          <input
            id="company-name"
            aria-invalid={Boolean(fieldErrors["create.name"])}
            aria-describedby={fieldErrors["create.name"] ? "err-create-name" : undefined}
            className="rounded-r-sm border border-border-strong p-3"
            value={companyName}
            onChange={(e) => setCompanyName(e.target.value)}
          />
          {fieldErrors["create.name"] && (
            <p id="err-create-name" className="text-sm text-error-text">
              {fieldErrors["create.name"]}
            </p>
          )}
          <label htmlFor="company-desc">Company description</label>
          <textarea
            id="company-desc"
            aria-invalid={Boolean(fieldErrors["create.description"])}
            aria-describedby={fieldErrors["create.description"] ? "err-create-desc" : undefined}
            className="rounded-r-sm border border-border-strong p-3"
            rows={2}
            value={companyDesc}
            onChange={(e) => setCompanyDesc(e.target.value)}
          />
          {fieldErrors["create.description"] && (
            <p id="err-create-desc" className="text-sm text-error-text">
              {fieldErrors["create.description"]}
            </p>
          )}
          <Button type="submit" loading={busy}>
            Create company
          </Button>
        </form>
      </Card>

      {selectedCompanyId && (
        <Card id="rec-jobs">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <h2>Company job listings</h2>
            <div className="flex flex-wrap items-center gap-2">
              <Button
                variant="secondary"
                disabled={jobsLoading || busy}
                onClick={() => {
                  setError("");
                  setConflictScope(null);
                  void loadJobs(selectedCompanyId);
                }}
              >
                Reload jobs
              </Button>
              {jobHasPrior && (
                <Button
                  variant="secondary"
                  disabled={jobsLoading || busy}
                  onClick={() => void loadJobs(selectedCompanyId)}
                >
                  First jobs page
                </Button>
              )}
              {jobCursor && (
                <Button
                  variant="secondary"
                  disabled={jobsLoading || busy}
                  onClick={() => void loadJobs(selectedCompanyId, jobCursor)}
                >
                  Next jobs page
                </Button>
              )}
            </div>
          </div>

          {jobsLoading ? (
            <p className="mt-3" aria-busy="true">
              Loading jobs…
            </p>
          ) : jobs.length === 0 ? (
            <p className="mt-3 text-text-secondary">No job listings created for this company yet.</p>
          ) : (
            <ul className="mt-4 grid gap-3">
              {jobs.map((job) => {
                const jobSummary = screeningSummaries[job.jobId];
                return (
                  <li key={job.jobId} className="grid gap-2 rounded-r-sm border border-border p-3">
                    <div className="flex flex-wrap items-center justify-between gap-3">
                      <div className="grid gap-1">
                        <span className="font-medium">{job.title}</span>
                        <div className="flex flex-wrap items-center gap-2 text-xs text-text-secondary">
                          <StatusBadge status={job.state} />
                          <span>{job.location}</span>
                          <span>
                            {job.clearedContentRevision === job.contentRevision
                              ? "Cleared for publish"
                              : "Pending clearance"}
                          </span>
                        </div>
                      </div>
                      <div className="flex flex-wrap items-center gap-2">
                        <Button
                          variant="secondary"
                          loading={loadingSummaryJobId === job.jobId}
                          disabled={busy || loadingSummaryJobId !== null}
                          aria-label={`Load screening summary for ${job.title}`}
                          onClick={() => void loadJobScreeningSummary(selectedCompanyId, job.jobId)}
                        >
                          Screening summary
                        </Button>
                        {job.state !== "CLOSED" && (
                          <Button
                            variant="secondary"
                            disabled={busy}
                            aria-label={`Edit ${job.title}`}
                            onClick={() => startEditingJob(job)}
                          >
                            Edit
                          </Button>
                        )}
                        {job.state === "DRAFT" && (
                          <Button
                            variant="primary"
                            disabled={busy}
                            aria-label={`Publish ${job.title}`}
                            onClick={() => void transitionJob(job, "publish")}
                          >
                            Publish
                          </Button>
                        )}
                        {job.state !== "CLOSED" && (
                          <Button
                            variant="destructive"
                            disabled={busy}
                            aria-label={`Close ${job.title}`}
                            onClick={() => void transitionJob(job, "close")}
                          >
                            Close
                          </Button>
                        )}
                      </div>
                    </div>
                    {jobSummary && (
                      <div
                        role="region"
                        aria-label={`Screening summary for ${job.title}`}
                        className="flex flex-wrap items-center gap-3 rounded-r-sm border border-border bg-surface-subtle px-3 py-2 text-xs text-text-secondary"
                      >
                        <span>
                          Applications:{" "}
                          <strong className="font-mono text-text-primary">
                            {jobSummary.totalApplications}
                          </strong>
                        </span>
                        <span>
                          Valid Stage 1 CVs:{" "}
                          <strong className="font-mono text-emerald-text">
                            {jobSummary.validEligibleApplicantCount}
                          </strong>
                        </span>
                        <span>
                          Pending / review:{" "}
                          <strong className="font-mono text-violet-dark">
                            {jobSummary.pendingOrReviewCount}
                          </strong>
                        </span>
                        <span>
                          Non-eligible / detached:{" "}
                          <strong className="font-mono text-text-primary">
                            {jobSummary.nonEligibleOrDetachedCount}
                          </strong>
                        </span>
                      </div>
                    )}
                  </li>
                );
              })}
            </ul>
          )}

          <form
            onSubmit={submitJob}
            noValidate
            className="mt-6 grid max-w-xl gap-3 border-t border-border pt-4"
            aria-busy={busy}
          >
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h3>{editingJobId ? "Edit job listing" : "Create draft job"}</h3>
              {editingJobId && (
                <Button type="button" variant="secondary" onClick={resetJobForm}>
                  Cancel edit
                </Button>
              )}
            </div>
            {editingJobId && (
              <AlertBanner tone="warning">
                Saving job edits clears content approval and returns published listings to DRAFT.
              </AlertBanner>
            )}
            <label htmlFor="job-title">Job title</label>
            <input
              id="job-title"
              aria-invalid={Boolean(fieldErrors["job.title"])}
              aria-describedby={fieldErrors["job.title"] ? "err-job-title" : undefined}
              className="rounded-r-sm border border-border-strong p-3"
              value={jobTitle}
              onChange={(e) => setJobTitle(e.target.value)}
            />
            {fieldErrors["job.title"] && (
              <p id="err-job-title" className="text-sm text-error-text">
                {fieldErrors["job.title"]}
              </p>
            )}
            <label htmlFor="job-desc">Job description</label>
            <textarea
              id="job-desc"
              aria-invalid={Boolean(fieldErrors["job.description"])}
              aria-describedby={fieldErrors["job.description"] ? "err-job-desc" : undefined}
              className="rounded-r-sm border border-border-strong p-3"
              rows={2}
              value={jobDesc}
              onChange={(e) => setJobDesc(e.target.value)}
            />
            {fieldErrors["job.description"] && (
              <p id="err-job-desc" className="text-sm text-error-text">
                {fieldErrors["job.description"]}
              </p>
            )}
            <label htmlFor="job-req-text">Requirements summary</label>
            <textarea
              id="job-req-text"
              aria-invalid={Boolean(fieldErrors["job.requirementsText"])}
              aria-describedby={fieldErrors["job.requirementsText"] ? "err-job-req-text" : undefined}
              className="rounded-r-sm border border-border-strong p-3"
              rows={2}
              value={jobReqText}
              onChange={(e) => setJobReqText(e.target.value)}
            />
            {fieldErrors["job.requirementsText"] && (
              <p id="err-job-req-text" className="text-sm text-error-text">
                {fieldErrors["job.requirementsText"]}
              </p>
            )}
            <label htmlFor="job-location">Location</label>
            <input
              id="job-location"
              aria-invalid={Boolean(fieldErrors["job.location"])}
              aria-describedby={fieldErrors["job.location"] ? "err-job-loc" : undefined}
              className="rounded-r-sm border border-border-strong p-3"
              value={jobLocation}
              onChange={(e) => setJobLocation(e.target.value)}
            />
            {fieldErrors["job.location"] && (
              <p id="err-job-loc" className="text-sm text-error-text">
                {fieldErrors["job.location"]}
              </p>
            )}
            <div className="grid gap-3 sm:grid-cols-2">
              <div className="grid gap-1">
                <label htmlFor="job-type">Employment type</label>
                <select
                  id="job-type"
                  className="rounded-r-sm border border-border-strong p-3"
                  value={jobType}
                  onChange={(e) => setJobType(e.target.value as EmploymentType)}
                >
                  {TYPES.map((t) => (
                    <option key={t} value={t}>
                      {t}
                    </option>
                  ))}
                </select>
              </div>
              <div className="grid gap-1">
                <label htmlFor="job-band">Experience band</label>
                <select
                  id="job-band"
                  className="rounded-r-sm border border-border-strong p-3"
                  value={jobBand}
                  onChange={(e) => setJobBand(e.target.value as ExperienceBand)}
                >
                  {BANDS.map((b) => (
                    <option key={b} value={b}>
                      {b}
                    </option>
                  ))}
                </select>
              </div>
            </div>

            <div className="grid gap-2 rounded-r-sm border border-border p-3">
              <div className="flex items-center justify-between gap-2">
                <span className="text-sm font-medium">Structured skill requirements</span>
                <Button
                  type="button"
                  variant="secondary"
                  onClick={() => setReqDrafts((prev) => [...prev, emptyReq()])}
                >
                  Add skill requirement
                </Button>
              </div>
              {reqDrafts.map((req, idx) => (
                <div key={idx} className="grid gap-2 border-t border-border pt-2">
                  <label htmlFor={`req-skill-${idx}`} className="text-xs">
                    Canonical skill UUID #{idx + 1}
                  </label>
                  <input
                    id={`req-skill-${idx}`}
                    className="rounded-r-sm border border-border-strong p-2 font-mono text-sm"
                    value={req.canonicalSkillId}
                    onChange={(e) =>
                      setReqDrafts((prev) =>
                        prev.map((r, i) => (i === idx ? { ...r, canonicalSkillId: e.target.value } : r)),
                      )
                    }
                  />
                  <div className="grid gap-2 sm:grid-cols-3">
                    <input
                      aria-label={`Taxonomy version #${idx + 1}`}
                      className="rounded-r-sm border border-border-strong p-2 text-sm"
                      placeholder="v1"
                      value={req.taxonomyVersion}
                      onChange={(e) =>
                        setReqDrafts((prev) =>
                          prev.map((r, i) => (i === idx ? { ...r, taxonomyVersion: e.target.value } : r)),
                        )
                      }
                    />
                    <select
                      aria-label={`Priority #${idx + 1}`}
                      className="rounded-r-sm border border-border-strong p-2 text-sm"
                      value={req.priority}
                      onChange={(e) =>
                        setReqDrafts((prev) =>
                          prev.map((r, i) =>
                            i === idx ? { ...r, priority: e.target.value as RequirementPriority } : r,
                          ),
                        )
                      }
                    >
                      <option value="REQUIRED">REQUIRED</option>
                      <option value="PREFERRED">PREFERRED</option>
                    </select>
                    <input
                      aria-label={`Minimum level #${idx + 1}`}
                      className="rounded-r-sm border border-border-strong p-2 text-sm"
                      placeholder="Min level (optional)"
                      value={req.minimumLevel}
                      onChange={(e) =>
                        setReqDrafts((prev) =>
                          prev.map((r, i) => (i === idx ? { ...r, minimumLevel: e.target.value } : r)),
                        )
                      }
                    />
                  </div>
                  <div>
                    <Button
                      type="button"
                      variant="secondary"
                      onClick={() => setReqDrafts((prev) => prev.filter((_, i) => i !== idx))}
                    >
                      Remove requirement #{idx + 1}
                    </Button>
                  </div>
                </div>
              ))}
            </div>

            <Button type="submit" loading={busy}>
              {editingJobId ? "Save job changes" : "Create draft job"}
            </Button>
          </form>
        </Card>
      )}
      {selectedCompanyId && (
        <>
          <RecruiterPipelinePanel
            key={`pipe-${selectedCompanyId}`}
            companyId={selectedCompanyId}
            jobs={jobs}
            onCorrelationId={handleChildCorrelationId}
          />
          <RecruiterProfileSearchPanel
            key={`search-${selectedCompanyId}`}
            companyId={selectedCompanyId}
            onShortlisted={handleProfileShortlisted}
            onCorrelationId={handleChildCorrelationId}
          />
          <RecruiterShortlistPanel
            key={`short-${selectedCompanyId}`}
            companyId={selectedCompanyId}
            refreshToken={shortlistRefreshToken}
            onCorrelationId={handleChildCorrelationId}
          />
        </>
      )}
      {(selectedCompany || correlationId) && (
        <TechnicalDetailsDrawer
          revision={selectedCompany?.revision}
          correlationId={correlationId ?? undefined}
        />
      )}
    </div>
  );
}
