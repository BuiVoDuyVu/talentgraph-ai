import { useCallback, useEffect, useRef, useState, type FormEvent, type ReactNode } from "react";
import { AlertBanner } from "../../components/ui/AlertBanner";
import { Button } from "../../components/ui/Button";
import { Card } from "../../components/ui/Card";
import { StatusBadge } from "../../components/ui/StatusBadge";
import { TechnicalDetailsDrawer } from "../../components/ui/TechnicalDetailsDrawer";
import {
  ApiFailure,
  type AccountControlView,
  type AccountResultView,
  type AuditEventView,
  type CompanyControlView,
  type CompanyResultView,
  type JobModerationResultView,
  type JobView,
  type Page,
  type ReasonCode,
} from "../../lib/api";
import { useAuth } from "../auth/AuthProvider";
import { AdminAiUsagePanel } from "./AdminAiUsagePanel";
import { AdminScreeningPanel } from "./AdminScreeningPanel";

type AuditFilterState = { action: string; targetToken: string; from: string; to: string };
const EMPTY_FILTERS: AuditFilterState = { action: "", targetToken: "", from: "", to: "" };

function ModerationTable({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="mt-4 overflow-x-auto rounded-r-sm" role="region" aria-label={label} tabIndex={0}>
      <table className="w-full border-collapse text-left text-sm">{children}</table>
    </div>
  );
}

export function AdminModerationWorkspace() {
  const { authedFetchWithMeta } = useAuth();
  const [accounts, setAccounts] = useState<AccountControlView[]>([]);
  const [accountCursor, setAccountCursor] = useState<string | null>(null);
  const [accountHasPriorPage, setAccountHasPriorPage] = useState(false);
  const [accountsLoading, setAccountsLoading] = useState(true);
  const [accountsError, setAccountsError] = useState("");

  const [companies, setCompanies] = useState<CompanyControlView[]>([]);
  const [companyCursor, setCompanyCursor] = useState<string | null>(null);
  const [companyHasPriorPage, setCompanyHasPriorPage] = useState(false);
  const [companiesLoading, setCompaniesLoading] = useState(true);
  const [companiesError, setCompaniesError] = useState("");

  const [jobs, setJobs] = useState<JobView[]>([]);
  const [jobCursor, setJobCursor] = useState<string | null>(null);
  const [jobHasPriorPage, setJobHasPriorPage] = useState(false);
  const [jobStateFilter, setJobStateFilter] = useState("");
  const [jobsLoading, setJobsLoading] = useState(true);
  const [jobsError, setJobsError] = useState("");
  const jobsSeqRef = useRef(0);

  const [audits, setAudits] = useState<AuditEventView[]>([]);
  const [auditCursor, setAuditCursor] = useState<string | null>(null);
  const [auditHasPriorPage, setAuditHasPriorPage] = useState(false);
  const [auditsLoading, setAuditsLoading] = useState(true);
  const [auditsError, setAuditsError] = useState("");
  const [filters, setFilters] = useState<AuditFilterState>(EMPTY_FILTERS);
  const [appliedFilters, setAppliedFilters] = useState<AuditFilterState>(EMPTY_FILTERS);

  const [disableReason, setDisableReason] = useState<ReasonCode>("POLICY_VIOLATION");
  const [busyId, setBusyId] = useState<string | null>(null);
  const [notice, setNotice] = useState("");
  const [error, setError] = useState("");
  const [lastAuditId, setLastAuditId] = useState<string | null>(null);
  const [correlationId, setCorrelationId] = useState<string | null>(null);

  const loadAccounts = useCallback(
    async (cursor?: string) => {
      setAccountsLoading(true);
      setAccountsError("");
      try {
        const qs = new URLSearchParams({ limit: "20" });
        if (cursor) qs.set("cursor", cursor);
        const { data: acctPage, correlationId: cid } = await authedFetchWithMeta<Page<AccountControlView>>(
          `admin/moderation/accounts?${qs.toString()}`,
        );
        if (cid) setCorrelationId(cid);
        setAccounts(Array.isArray(acctPage?.items) ? acctPage.items : []);
        setAccountCursor(acctPage?.page?.nextCursor ?? null);
        setAccountHasPriorPage(Boolean(cursor));
      } catch (failure) {
        const res = failure instanceof ApiFailure ? failure : null;
        setCorrelationId(res?.correlationId ?? null);
        setAccountsError("Could not load account controls.");
      } finally {
        setAccountsLoading(false);
      }
    },
    [authedFetchWithMeta],
  );

  const loadCompanies = useCallback(
    async (cursor?: string) => {
      setCompaniesLoading(true);
      setCompaniesError("");
      try {
        const qs = new URLSearchParams({ limit: "20" });
        if (cursor) qs.set("cursor", cursor);
        const { data: page, correlationId: cid } = await authedFetchWithMeta<Page<CompanyControlView>>(
          `admin/moderation/companies?${qs.toString()}`,
        );
        if (cid) setCorrelationId(cid);
        setCompanies(Array.isArray(page?.items) ? page.items : []);
        setCompanyCursor(page?.page?.nextCursor ?? null);
        setCompanyHasPriorPage(Boolean(cursor));
      } catch (failure) {
        const res = failure instanceof ApiFailure ? failure : null;
        setCorrelationId(res?.correlationId ?? null);
        setCompaniesError("Could not load company controls.");
      } finally {
        setCompaniesLoading(false);
      }
    },
    [authedFetchWithMeta],
  );

  const loadJobs = useCallback(
    async (state: string, cursor?: string) => {
      const seq = ++jobsSeqRef.current;
      setJobsLoading(true);
      setJobsError("");
      try {
        const qs = new URLSearchParams({ limit: "20" });
        if (state) qs.set("state", state);
        if (cursor) qs.set("cursor", cursor);
        const { data: page, correlationId: cid } = await authedFetchWithMeta<Page<JobView>>(
          `admin/moderation/jobs?${qs.toString()}`,
        );
        if (seq !== jobsSeqRef.current) return;
        if (cid) setCorrelationId(cid);
        setJobs(Array.isArray(page?.items) ? page.items : []);
        setJobCursor(page?.page?.nextCursor ?? null);
        setJobHasPriorPage(Boolean(cursor));
      } catch (failure) {
        if (seq !== jobsSeqRef.current) return;
        const res = failure instanceof ApiFailure ? failure : null;
        setCorrelationId(res?.correlationId ?? null);
        setJobsError("Could not load job moderation queue.");
      } finally {
        if (seq === jobsSeqRef.current) setJobsLoading(false);
      }
    },
    [authedFetchWithMeta],
  );

  const loadAudits = useCallback(
    async (activeFilters: AuditFilterState, cursor?: string) => {
      setAuditsLoading(true);
      setAuditsError("");
      try {
        const qs = new URLSearchParams({ limit: "20" });
        if (activeFilters.action.trim()) qs.set("action", activeFilters.action.trim());
        if (activeFilters.targetToken.trim()) qs.set("targetToken", activeFilters.targetToken.trim());
        if (activeFilters.from.trim()) qs.set("from", activeFilters.from.trim());
        if (activeFilters.to.trim()) qs.set("to", activeFilters.to.trim());
        if (cursor) qs.set("cursor", cursor);
        const { data: auditPage, correlationId: cid } = await authedFetchWithMeta<Page<AuditEventView>>(
          `admin/audit-events?${qs.toString()}`,
        );
        if (cid) setCorrelationId(cid);
        setAudits(Array.isArray(auditPage?.items) ? auditPage.items : []);
        setAuditCursor(auditPage?.page?.nextCursor ?? null);
        setAuditHasPriorPage(Boolean(cursor));
      } catch (failure) {
        const res = failure instanceof ApiFailure ? failure : null;
        setCorrelationId(res?.correlationId ?? null);
        setAuditsError(
          res?.status === 422
            ? "Invalid audit filter values (check ISO-8601 UTC timestamps and ensure from < to)."
            : "Could not load redacted audit events.",
        );
      } finally {
        setAuditsLoading(false);
      }
    },
    [authedFetchWithMeta],
  );

  useEffect(() => {
    void loadAccounts();
    void loadCompanies();
    void loadJobs("");
    void loadAudits(EMPTY_FILTERS);
    return () => {
      jobsSeqRef.current++;
    };
  }, [loadAccounts, loadCompanies, loadJobs, loadAudits]);

  async function toggleAccount(account: AccountControlView) {
    setBusyId(account.accountId);
    setError("");
    setNotice("");
    setCorrelationId(null);
    const nextEnabled = !account.enabled;
    const reasonCode: ReasonCode = nextEnabled ? "ACCESS_RESTORED" : disableReason;
    try {
      const { data: result, correlationId: cid } = await authedFetchWithMeta<AccountResultView>(
        `admin/accounts/${account.accountId}`,
        {
          method: "PATCH",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            enabled: nextEnabled,
            expectedSessionEpoch: account.sessionEpoch,
            reasonCode,
          }),
        },
      );
      setCorrelationId(cid);
      setLastAuditId(result.auditId);
      setNotice(`Account updated (${nextEnabled ? "enabled" : "disabled"}) and audited.`);
      await Promise.all([loadAccounts(), loadAudits(appliedFilters)]);
    } catch (failure) {
      const res = failure instanceof ApiFailure ? failure : null;
      setCorrelationId(res?.correlationId ?? null);
      setError(
        res?.status === 409 && res.detail?.errorCode === "INVALID_STATE"
          ? "Action blocked: cannot disable the final enabled administrator or repeat the same state."
          : res?.status === 409
            ? "Session epoch conflict. Reload accounts before retrying."
            : "Could not apply account moderation.",
      );
    } finally {
      setBusyId(null);
    }
  }

  async function toggleCompany(company: CompanyControlView) {
    setBusyId(company.companyId);
    setError("");
    setNotice("");
    setCorrelationId(null);
    const nextEnabled = !company.enabled;
    const reasonCode: ReasonCode = nextEnabled ? "ACCESS_RESTORED" : disableReason;
    try {
      const { data: result, correlationId: cid } = await authedFetchWithMeta<CompanyResultView>(
        `admin/companies/${company.companyId}`,
        {
          method: "PATCH",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ enabled: nextEnabled, expectedRevision: company.revision, reasonCode }),
        },
      );
      setCorrelationId(cid);
      setLastAuditId(result.auditId);
      setNotice(`Company updated (${nextEnabled ? "enabled" : "disabled"}) and audited.`);
      await Promise.all([loadCompanies(), loadAudits(appliedFilters)]);
    } catch (failure) {
      const res = failure instanceof ApiFailure ? failure : null;
      setCorrelationId(res?.correlationId ?? null);
      setError(
        res?.status === 409 && res.detail?.errorCode === "INVALID_STATE"
          ? "Company is already in that enabled state."
          : res?.status === 409
            ? "Company revision conflict. Reload companies before retrying."
            : "Could not moderate company.",
      );
    } finally {
      setBusyId(null);
    }
  }

  async function moderateJob(job: JobView, action: "clearance" | "suppression") {
    setBusyId(job.jobId);
    setError("");
    setNotice("");
    setCorrelationId(null);
    const reasonCode: ReasonCode = action === "clearance" ? "CONTENT_REVIEW_CLEARED" : disableReason;
    try {
      const { data: result, correlationId: cid } = await authedFetchWithMeta<JobModerationResultView>(
        `admin/jobs/${job.jobId}/${action}`,
        {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            expectedRevision: job.rowRevision,
            contentRevision: job.contentRevision,
            reasonCode,
          }),
        },
      );
      setCorrelationId(cid);
      setLastAuditId(result.auditId);
      setNotice(
        action === "clearance" ? "Job content revision cleared and audited." : "Job suppressed and audited.",
      );
      await Promise.all([loadJobs(jobStateFilter), loadAudits(appliedFilters)]);
    } catch (failure) {
      const res = failure instanceof ApiFailure ? failure : null;
      setCorrelationId(res?.correlationId ?? null);
      setError(
        res?.status === 409 && res.detail?.errorCode === "INVALID_STATE"
          ? `Job is not eligible for ${action} in its current state.`
          : res?.status === 409
            ? "Job revision conflict. Reload jobs before retrying."
            : `Could not apply job ${action}.`,
      );
    } finally {
      setBusyId(null);
    }
  }

  function applyAuditFilters(event: FormEvent) {
    event.preventDefault();
    const next = { ...filters };
    setAppliedFilters(next);
    void loadAudits(next);
  }

  function clearAuditFilters() {
    setFilters(EMPTY_FILTERS);
    setAppliedFilters(EMPTY_FILTERS);
    void loadAudits(EMPTY_FILTERS);
  }

  return (
    <div className="grid min-w-0 grid-cols-1 gap-6">
      <h1>Admin workspace</h1>
      <AlertBanner tone="info">
        Scoped moderation controls and append-only redacted audit history (no raw CV access).
      </AlertBanner>
      {notice && <AlertBanner tone="success">{notice}</AlertBanner>}
      {error && <AlertBanner tone="error">{error}</AlertBanner>}

      <Card>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2>Account controls</h2>
          <div className="flex flex-wrap items-center gap-2">
            <label htmlFor="disable-reason" className="text-sm font-medium">
              Disable / suppress reason
            </label>
            <select
              id="disable-reason"
              className="rounded-r-sm border border-border-strong px-3 py-2"
              value={disableReason}
              onChange={(e) => setDisableReason(e.target.value as ReasonCode)}
            >
              <option value="POLICY_VIOLATION">POLICY_VIOLATION</option>
              <option value="SYNTHETIC_CHECK_FAILED">SYNTHETIC_CHECK_FAILED</option>
            </select>
            <Button
              variant="secondary"
              disabled={accountsLoading || busyId !== null}
              onClick={() => void loadAccounts()}
            >
              Reload
            </Button>
            {accountHasPriorPage && (
              <Button
                variant="secondary"
                disabled={accountsLoading || busyId !== null}
                onClick={() => void loadAccounts()}
              >
                First page
              </Button>
            )}
            {accountCursor && (
              <Button
                variant="secondary"
                disabled={accountsLoading || busyId !== null}
                onClick={() => void loadAccounts(accountCursor)}
              >
                Next accounts page
              </Button>
            )}
          </div>
        </div>
        {accountsLoading ? (
          <p className="mt-4" aria-busy="true">
            Loading accounts…
          </p>
        ) : accountsError ? (
          <div className="mt-4 grid gap-3">
            <AlertBanner tone="error">{accountsError}</AlertBanner>
            <div>
              <Button variant="secondary" onClick={() => void loadAccounts()}>
                Retry accounts
              </Button>
            </div>
          </div>
        ) : accounts.length === 0 ? (
          <p className="mt-4 text-text-secondary">No accounts found.</p>
        ) : (
          <ModerationTable label="Account controls table">
            <thead>
              <tr className="border-b border-border">
                <th scope="col" className="py-2 pr-3">
                  Account
                </th>
                <th scope="col" className="py-2 pr-3">
                  Role
                </th>
                <th scope="col" className="py-2 pr-3">
                  Status
                </th>
                <th scope="col" className="py-2 pr-3">
                  Epoch
                </th>
                <th scope="col" className="py-2">
                  Action
                </th>
              </tr>
            </thead>
            <tbody>
              {accounts.map((acct) => {
                const shortId = acct.accountId.slice(0, 8);
                return (
                  <tr key={acct.accountId} className="border-b border-border">
                    <td className="py-2 pr-3 font-mono">{shortId}…</td>
                    <td className="py-2 pr-3">
                      <StatusBadge status={acct.role} />
                    </td>
                    <td className="py-2 pr-3">{acct.enabled ? "Enabled" : "Disabled"}</td>
                    <td className="py-2 pr-3 font-mono">{acct.sessionEpoch}</td>
                    <td className="py-2">
                      <Button
                        variant={acct.enabled ? "destructive" : "primary"}
                        loading={busyId === acct.accountId}
                        disabled={busyId !== null}
                        aria-label={`${acct.enabled ? "Disable" : "Restore"} account ${shortId}`}
                        onClick={() => void toggleAccount(acct)}
                      >
                        {acct.enabled ? "Disable" : "Restore"}
                      </Button>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </ModerationTable>
        )}
      </Card>

      <Card>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2>Company moderation</h2>
          <div className="flex flex-wrap items-center gap-2">
            <Button
              variant="secondary"
              disabled={companiesLoading || busyId !== null}
              onClick={() => void loadCompanies()}
            >
              Reload companies
            </Button>
            {companyHasPriorPage && (
              <Button
                variant="secondary"
                disabled={companiesLoading || busyId !== null}
                onClick={() => void loadCompanies()}
              >
                First companies page
              </Button>
            )}
            {companyCursor && (
              <Button
                variant="secondary"
                disabled={companiesLoading || busyId !== null}
                onClick={() => void loadCompanies(companyCursor)}
              >
                Next companies page
              </Button>
            )}
          </div>
        </div>
        {companiesLoading ? (
          <p className="mt-4" aria-busy="true">
            Loading companies…
          </p>
        ) : companiesError ? (
          <div className="mt-4 grid gap-3">
            <AlertBanner tone="error">{companiesError}</AlertBanner>
            <div>
              <Button variant="secondary" onClick={() => void loadCompanies()}>
                Retry companies
              </Button>
            </div>
          </div>
        ) : companies.length === 0 ? (
          <p className="mt-4 text-text-secondary">No companies registered yet.</p>
        ) : (
          <ModerationTable label="Company moderation table">
            <thead>
              <tr className="border-b border-border">
                <th scope="col" className="py-2 pr-3">
                  Company
                </th>
                <th scope="col" className="py-2 pr-3">
                  Status
                </th>
                <th scope="col" className="py-2 pr-3">
                  Revision
                </th>
                <th scope="col" className="py-2">
                  Action
                </th>
              </tr>
            </thead>
            <tbody>
              {companies.map((comp) => (
                <tr key={comp.companyId} className="border-b border-border">
                  <td className="py-2 pr-3 font-medium">{comp.name}</td>
                  <td className="py-2 pr-3">{comp.enabled ? "Enabled" : "Disabled"}</td>
                  <td className="py-2 pr-3 font-mono">{comp.revision}</td>
                  <td className="py-2">
                    <Button
                      variant={comp.enabled ? "destructive" : "primary"}
                      loading={busyId === comp.companyId}
                      disabled={busyId !== null}
                      aria-label={`${comp.enabled ? "Disable" : "Enable"} company ${comp.name}`}
                      onClick={() => void toggleCompany(comp)}
                    >
                      {comp.enabled ? "Disable" : "Enable"}
                    </Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </ModerationTable>
        )}
      </Card>

      <Card>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2>Job clearance &amp; suppression</h2>
          <div className="flex flex-wrap items-center gap-2">
            <label htmlFor="job-state-filter" className="text-sm font-medium">
              State
            </label>
            <select
              id="job-state-filter"
              className="rounded-r-sm border border-border-strong px-3 py-2 text-sm"
              value={jobStateFilter}
              onChange={(e) => {
                setJobStateFilter(e.target.value);
                void loadJobs(e.target.value);
              }}
            >
              <option value="">All</option>
              <option value="DRAFT">DRAFT</option>
              <option value="PUBLISHED">PUBLISHED</option>
              <option value="CLOSED">CLOSED</option>
            </select>
            <Button
              variant="secondary"
              disabled={jobsLoading || busyId !== null}
              onClick={() => void loadJobs(jobStateFilter)}
            >
              Reload jobs
            </Button>
            {jobHasPriorPage && (
              <Button
                variant="secondary"
                disabled={jobsLoading || busyId !== null}
                onClick={() => void loadJobs(jobStateFilter)}
              >
                First jobs page
              </Button>
            )}
            {jobCursor && (
              <Button
                variant="secondary"
                disabled={jobsLoading || busyId !== null}
                onClick={() => void loadJobs(jobStateFilter, jobCursor)}
              >
                Next jobs page
              </Button>
            )}
          </div>
        </div>
        {jobsLoading ? (
          <p className="mt-4" aria-busy="true">
            Loading jobs…
          </p>
        ) : jobsError ? (
          <div className="mt-4 grid gap-3">
            <AlertBanner tone="error">{jobsError}</AlertBanner>
            <div>
              <Button variant="secondary" onClick={() => void loadJobs(jobStateFilter)}>
                Retry jobs
              </Button>
            </div>
          </div>
        ) : jobs.length === 0 ? (
          <p className="mt-4 text-text-secondary">No jobs in this moderation view.</p>
        ) : (
          <ModerationTable label="Job moderation table">
            <thead>
              <tr className="border-b border-border">
                <th scope="col" className="py-2 pr-3">
                  Title
                </th>
                <th scope="col" className="py-2 pr-3">
                  State
                </th>
                <th scope="col" className="py-2 pr-3">
                  Revisions
                </th>
                <th scope="col" className="py-2">
                  Actions
                </th>
              </tr>
            </thead>
            <tbody>
              {jobs.map((job) => (
                <tr key={job.jobId} className="border-b border-border">
                  <td className="py-2 pr-3 font-medium">{job.title}</td>
                  <td className="py-2 pr-3">
                    <StatusBadge status={job.state} />
                  </td>
                  <td className="py-2 pr-3 font-mono">
                    row {job.rowRevision} · content {job.contentRevision} · cleared{" "}
                    {job.clearedContentRevision ?? "none"}
                  </td>
                  <td className="py-2">
                    {job.state === "CLOSED" ? (
                      <span className="text-text-secondary">Terminal (closed)</span>
                    ) : (
                      <div className="flex flex-wrap gap-2">
                        {job.state === "DRAFT" && job.clearedContentRevision !== job.contentRevision && (
                          <Button
                            variant="primary"
                            disabled={busyId !== null}
                            loading={busyId === job.jobId}
                            aria-label={`Clear job ${job.title}`}
                            onClick={() => void moderateJob(job, "clearance")}
                          >
                            Clear
                          </Button>
                        )}
                        {(job.state === "PUBLISHED" ||
                          (job.state === "DRAFT" && job.clearedContentRevision !== null)) && (
                          <Button
                            variant="destructive"
                            disabled={busyId !== null}
                            loading={busyId === job.jobId}
                            aria-label={`Suppress job ${job.title}`}
                            onClick={() => void moderateJob(job, "suppression")}
                          >
                            Suppress
                          </Button>
                        )}
                      </div>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </ModerationTable>
        )}
      </Card>

      <AdminScreeningPanel
        onCorrelationId={(cid) => {
          if (cid) setCorrelationId(cid);
        }}
        onDecisionCommitted={() => {
          void loadAudits(appliedFilters);
        }}
      />

      <AdminAiUsagePanel onCorrelation={setCorrelationId} />

      <Card>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2>Redacted audit events</h2>
          <div className="flex items-center gap-2">
            {auditHasPriorPage && (
              <Button
                variant="secondary"
                disabled={auditsLoading}
                onClick={() => void loadAudits(appliedFilters)}
              >
                First audit page
              </Button>
            )}
            {auditCursor && (
              <Button
                variant="secondary"
                disabled={auditsLoading}
                onClick={() => void loadAudits(appliedFilters, auditCursor)}
              >
                Next page
              </Button>
            )}
          </div>
        </div>

        <form
          onSubmit={applyAuditFilters}
          noValidate
          className="mt-4 grid gap-3 sm:grid-cols-2 lg:grid-cols-4"
        >
          <div className="grid gap-1">
            <label htmlFor="audit-action" className="text-xs font-medium">
              Action
            </label>
            <input
              id="audit-action"
              className="rounded-r-sm border border-border-strong px-3 py-2 text-sm"
              placeholder="ACCOUNT_DISABLED"
              value={filters.action}
              onChange={(e) => setFilters((prev) => ({ ...prev, action: e.target.value }))}
            />
          </div>
          <div className="grid gap-1">
            <label htmlFor="audit-target" className="text-xs font-medium">
              Opaque target token
            </label>
            <input
              id="audit-target"
              className="rounded-r-sm border border-border-strong px-3 py-2 text-sm font-mono"
              placeholder="account_..."
              value={filters.targetToken}
              onChange={(e) => setFilters((prev) => ({ ...prev, targetToken: e.target.value }))}
            />
          </div>
          <div className="grid gap-1">
            <label htmlFor="audit-from" className="text-xs font-medium">
              From (UTC ISO-8601)
            </label>
            <input
              id="audit-from"
              className="rounded-r-sm border border-border-strong px-3 py-2 text-sm font-mono"
              placeholder="2026-12-01T00:00:00Z"
              value={filters.from}
              onChange={(e) => setFilters((prev) => ({ ...prev, from: e.target.value }))}
            />
          </div>
          <div className="grid gap-1">
            <label htmlFor="audit-to" className="text-xs font-medium">
              To (UTC ISO-8601)
            </label>
            <input
              id="audit-to"
              className="rounded-r-sm border border-border-strong px-3 py-2 text-sm font-mono"
              placeholder="2026-12-02T00:00:00Z"
              value={filters.to}
              onChange={(e) => setFilters((prev) => ({ ...prev, to: e.target.value }))}
            />
          </div>
          <div className="flex items-center gap-2 sm:col-span-2 lg:col-span-4">
            <Button type="submit" variant="primary" disabled={auditsLoading}>
              Apply filters
            </Button>
            <Button type="button" variant="secondary" disabled={auditsLoading} onClick={clearAuditFilters}>
              Clear filters
            </Button>
          </div>
        </form>

        {auditsLoading ? (
          <p className="mt-4" aria-busy="true">
            Loading audit events…
          </p>
        ) : auditsError ? (
          <div className="mt-4 grid gap-3">
            <AlertBanner tone="error">{auditsError}</AlertBanner>
            <div>
              <Button variant="secondary" onClick={() => void loadAudits(appliedFilters)}>
                Retry audit events
              </Button>
            </div>
          </div>
        ) : audits.length === 0 ? (
          <p className="mt-4 text-text-secondary">No audit events recorded yet.</p>
        ) : (
          <ModerationTable label="Redacted audit events table">
            <thead>
              <tr className="border-b border-border">
                <th scope="col" className="py-2 pr-3">
                  Action
                </th>
                <th scope="col" className="py-2 pr-3">
                  Target
                </th>
                <th scope="col" className="py-2 pr-3">
                  Reason
                </th>
                <th scope="col" className="py-2">
                  Occurred
                </th>
              </tr>
            </thead>
            <tbody>
              {audits.map((ev) => (
                <tr key={ev.auditId} className="border-b border-border">
                  <td className="py-2 pr-3 font-medium">{ev.action}</td>
                  <td className="py-2 pr-3 font-mono">
                    {ev.targetKind}:{ev.targetToken}
                  </td>
                  <td className="py-2 pr-3">{ev.reasonCode}</td>
                  <td className="py-2 font-mono">{ev.occurredAt}</td>
                </tr>
              ))}
            </tbody>
          </ModerationTable>
        )}
      </Card>
      {(lastAuditId || correlationId) && (
        <TechnicalDetailsDrawer
          auditId={lastAuditId ?? undefined}
          correlationId={correlationId ?? undefined}
        />
      )}
    </div>
  );
}
