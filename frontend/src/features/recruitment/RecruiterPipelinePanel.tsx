import { useCallback, useEffect, useRef, useState } from 'react'
import { AlertBanner } from '../../components/ui/AlertBanner'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { DashboardKpiGrid, isValidDashboardCounts } from '../../components/ui/DashboardKpiGrid'
import { StatusBadge } from '../../components/ui/StatusBadge'
import {
  ApiFailure,
  type ApplicationStage,
  type ApplicationView,
  type DashboardCounts,
  type JobView,
  type Page,
  type StageEventView,
} from '../../lib/api'
import { useAuth } from '../auth/AuthProvider'

const STAGES: ApplicationStage[] = ['SUBMITTED', 'IN_REVIEW', 'OFFERED', 'REJECTED']

const LEGAL_NEXT: Record<ApplicationStage, { stage: ApplicationStage; label: string; variant: 'primary' | 'secondary' | 'destructive' }[]> = {
  SUBMITTED: [
    { stage: 'IN_REVIEW', label: 'Begin review', variant: 'primary' },
    { stage: 'REJECTED', label: 'Reject', variant: 'destructive' },
  ],
  IN_REVIEW: [
    { stage: 'OFFERED', label: 'Record offer', variant: 'primary' },
    { stage: 'REJECTED', label: 'Reject', variant: 'destructive' },
  ],
  OFFERED: [],
  REJECTED: [],
}

type BusyStageAction = {
  appId: string
  stage: ApplicationStage
}

function isValidApplicationView(value: unknown): value is ApplicationView {
  if (!value || typeof value !== 'object') return false
  const v = value as Record<string, unknown>
  return (
    typeof v.applicationId === 'string' &&
    typeof v.jobId === 'string' &&
    typeof v.stage === 'string' &&
    STAGES.includes(v.stage as ApplicationStage)
  )
}

function describePipelineError(failure: unknown, fallback: string): string {
  const res = failure instanceof ApiFailure ? failure : null
  if (res?.status === 409 && res.detail?.errorCode === 'APPLICATION_HISTORY_FROZEN') {
    return 'Application history is frozen because the candidate revoked their profile. Reload the pipeline.'
  }
  if (res?.status === 409 && res.detail?.errorCode === 'REVISION_CONFLICT') {
    return 'Application changed by another recruiter. Reload the pipeline before retrying.'
  }
  if (res?.status === 409 && res.detail?.errorCode === 'INTENT_CONFLICT') {
    return 'That stage command conflicted with an earlier recorded transition. Reload the pipeline.'
  }
  if (res?.status === 422 && res.detail?.errorCode === 'INVALID_EDGE') {
    return 'That stage transition is not allowed from the current application stage.'
  }
  if (res?.status === 400 && res.detail?.errorCode === 'INVALID_CURSOR') {
    return 'That page cursor is no longer valid. Reload from the first page.'
  }
  if (res?.status === 404) {
    return 'Company or application is no longer accessible.'
  }
  return fallback
}

export function RecruiterPipelinePanel({
  companyId,
  jobs,
  onCorrelationId,
}: {
  companyId: string
  jobs: JobView[]
  onCorrelationId?: (cid: string | null) => void
}) {
  const { authedFetchWithMeta } = useAuth()
  const [counts, setCounts] = useState<DashboardCounts | null>(null)
  const [applications, setApplications] = useState<ApplicationView[]>([])
  const [appCursor, setAppCursor] = useState<string | null>(null)
  const [appHasPrior, setAppHasPrior] = useState(false)
  const [jobFilter, setJobFilter] = useState('')
  const [stageFilter, setStageFilter] = useState('')
  const [loading, setLoading] = useState(true)
  const [appsLoading, setAppsLoading] = useState(false)
  const [busyAction, setBusyAction] = useState<BusyStageAction | null>(null)
  const [inspectingAppId, setInspectingAppId] = useState<string | null>(null)
  const [selectedApp, setSelectedApp] = useState<ApplicationView | null>(null)
  const [detailError, setDetailError] = useState('')
  const [notice, setNotice] = useState('')
  const [error, setError] = useState('')
  const [needsReload, setNeedsReload] = useState(false)

  const allSeqRef = useRef(0)
  const appsSeqRef = useRef(0)
  const mutationSeqRef = useRef(0)
  const detailSeqRef = useRef(0)
  const jobFilterRef = useRef(jobFilter)
  jobFilterRef.current = jobFilter
  const stageFilterRef = useRef(stageFilter)
  stageFilterRef.current = stageFilter
  const onCidRef = useRef(onCorrelationId)
  onCidRef.current = onCorrelationId
  const commandKeysRef = useRef<Map<string, string>>(new Map())
  const detailPanelRef = useRef<HTMLElement | null>(null)
  const lastInspectTriggerRef = useRef<HTMLButtonElement | null>(null)
  const pendingFocusRestoreRef = useRef(false)

  const jobTitles = new Map(jobs.map(j => [j.jobId, j.title]))

  const resetDetails = useCallback((restoreFocus = false) => {
    detailSeqRef.current++
    pendingFocusRestoreRef.current = restoreFocus
    setInspectingAppId(null)
    setSelectedApp(null)
    setDetailError('')
  }, [])

  useEffect(() => {
    if (selectedApp) {
      pendingFocusRestoreRef.current = false
      detailPanelRef.current?.focus()
    } else if (pendingFocusRestoreRef.current && inspectingAppId === null) {
      pendingFocusRestoreRef.current = false
      lastInspectTriggerRef.current?.focus()
    }
  }, [selectedApp, inspectingAppId])

  const loadApplications = useCallback(async (
    targetCompanyId: string,
    jobId: string,
    stage: string,
    cursor?: string,
    standalone = false,
    previousFilters?: { jobId: string; stage: string },
  ) => {
    const seq = ++appsSeqRef.current
    if (standalone) {
      resetDetails(false)
      setAppsLoading(true)
      setError('')
      setNotice('')
      setNeedsReload(false)
    }
    try {
      const qs = new URLSearchParams({ limit: '20' })
      if (jobId) qs.set('jobId', jobId)
      if (stage) qs.set('stage', stage)
      if (cursor) qs.set('cursor', cursor)
      const { data: page, correlationId: cid } = await authedFetchWithMeta<Page<ApplicationView>>(
        `companies/${encodeURIComponent(targetCompanyId)}/applications?${qs.toString()}`,
        { method: 'GET' },
      )
      if (seq !== appsSeqRef.current) return
      if (cid) onCidRef.current?.(cid)
      setApplications(Array.isArray(page?.items) ? page.items : [])
      setAppCursor(page?.page?.nextCursor ?? null)
      setAppHasPrior(Boolean(cursor))
    } catch (failure) {
      if (seq !== appsSeqRef.current) return
      const res = failure instanceof ApiFailure ? failure : null
      if (res?.correlationId) onCidRef.current?.(res.correlationId)
      if (previousFilters) {
        setJobFilter(previousFilters.jobId)
        setStageFilter(previousFilters.stage)
      }
      if (res?.status === 400 && res.detail?.errorCode === 'INVALID_CURSOR') {
        setAppCursor(null)
        setAppHasPrior(false)
      }
      if (standalone) {
        setError(describePipelineError(failure, 'Could not load company applications.'))
      } else {
        throw failure
      }
    } finally {
      if (standalone && seq === appsSeqRef.current) setAppsLoading(false)
    }
  }, [authedFetchWithMeta, resetDetails])

  const loadAll = useCallback(async (clearNotice = true) => {
    const seq = ++allSeqRef.current
    resetDetails(false)
    setLoading(true)
    setAppsLoading(false)
    setError('')
    if (clearNotice) setNotice('')
    setNeedsReload(false)
    commandKeysRef.current.clear()
    try {
      const [dashRes] = await Promise.all([
        authedFetchWithMeta<DashboardCounts>(`companies/${encodeURIComponent(companyId)}/dashboard`, { method: 'GET' }),
        loadApplications(companyId, jobFilterRef.current, stageFilterRef.current, undefined, false),
      ])
      if (seq !== allSeqRef.current) return
      if (dashRes.correlationId) onCidRef.current?.(dashRes.correlationId)
      setCounts(isValidDashboardCounts(dashRes.data) ? dashRes.data : null)
    } catch (failure) {
      if (seq !== allSeqRef.current) return
      const res = failure instanceof ApiFailure ? failure : null
      if (res?.correlationId) onCidRef.current?.(res.correlationId)
      setError(describePipelineError(failure, 'Could not load company pipeline.'))
    } finally {
      if (seq === allSeqRef.current) setLoading(false)
    }
  }, [authedFetchWithMeta, companyId, loadApplications, resetDetails])

  useEffect(() => {
    mutationSeqRef.current++
    detailSeqRef.current++
    setCounts(null)
    setApplications([])
    setAppCursor(null)
    setAppHasPrior(false)
    setJobFilter('')
    setStageFilter('')
    jobFilterRef.current = ''
    stageFilterRef.current = ''
    setAppsLoading(false)
    setInspectingAppId(null)
    setSelectedApp(null)
    setDetailError('')
    setNotice('')
    setError('')
    setNeedsReload(false)
    setBusyAction(null)
    commandKeysRef.current.clear()
    void loadAll(true)
    return () => {
      allSeqRef.current++
      appsSeqRef.current++
      mutationSeqRef.current++
      detailSeqRef.current++
    }
  }, [companyId, loadAll])

  async function inspectApplication(applicationId: string, trigger?: HTMLButtonElement | null) {
    if (inspectingAppId !== null || loading || appsLoading || busyAction !== null) return
    if (trigger) lastInspectTriggerRef.current = trigger
    const seq = ++detailSeqRef.current
    setInspectingAppId(applicationId)
    setDetailError('')
    try {
      const { data: detail, correlationId: cid } = await authedFetchWithMeta<ApplicationView>(
        `companies/${encodeURIComponent(companyId)}/applications/${encodeURIComponent(applicationId)}`,
        { method: 'GET' },
      )
      if (seq !== detailSeqRef.current) return
      if (cid) onCidRef.current?.(cid)
      if (isValidApplicationView(detail)) {
        setSelectedApp({ ...detail, history: Array.isArray(detail.history) ? detail.history : [] })
      } else {
        setSelectedApp(null)
        setDetailError('Received an unexpected application detail response.')
      }
    } catch (failure) {
      if (seq !== detailSeqRef.current) return
      const res = failure instanceof ApiFailure ? failure : null
      if (res?.correlationId) onCidRef.current?.(res.correlationId)
      setSelectedApp(null)
      setDetailError(describePipelineError(failure, 'Could not load application details.'))
    } finally {
      if (seq === detailSeqRef.current) setInspectingAppId(null)
    }
  }

  async function moveStage(app: ApplicationView, targetStage: ApplicationStage) {
    if (busyAction !== null || loading || appsLoading || inspectingAppId !== null || app.subjectRevoked) return
    resetDetails(false)
    const lSeq = allSeqRef.current
    const mSeq = ++mutationSeqRef.current
    setBusyAction({ appId: app.applicationId, stage: targetStage })
    setError('')
    setNotice('')
    setNeedsReload(false)
    const intentKey = `${companyId}:${app.applicationId}:${app.revision}:${targetStage}`
    let commandId = commandKeysRef.current.get(intentKey)
    if (!commandId) {
      commandId = crypto.randomUUID()
      commandKeysRef.current.set(intentKey, commandId)
    }
    try {
      const { data: ev, correlationId: cid } = await authedFetchWithMeta<StageEventView>(
        `companies/${encodeURIComponent(companyId)}/applications/${encodeURIComponent(app.applicationId)}/stages`,
        {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            commandId,
            expectedRevision: app.revision,
            targetStage,
          }),
        },
      )
      if (lSeq !== allSeqRef.current || mSeq !== mutationSeqRef.current) return
      if (cid) onCidRef.current?.(cid)
      commandKeysRef.current.delete(intentKey)
      setNotice(`Application moved to ${ev?.stage ?? targetStage} (manual recruiter decision recorded and audited).`)
      await loadAll(false)
    } catch (failure) {
      if (lSeq !== allSeqRef.current || mSeq !== mutationSeqRef.current) return
      const res = failure instanceof ApiFailure ? failure : null
      if (res?.correlationId) onCidRef.current?.(res.correlationId)
      const isRetryable = !res || res.status === 0 || res.status === 429 || res.status >= 500 || Boolean(res.detail?.retryable)
      if (!isRetryable) {
        commandKeysRef.current.delete(intentKey)
      }
      if (res?.status === 409) {
        setNeedsReload(true)
      }
      setError(describePipelineError(failure, 'Could not update application stage.'))
    } finally {
      if (mSeq === mutationSeqRef.current) setBusyAction(null)
    }
  }

  return <Card id="rec-pipeline" aria-busy={loading || appsLoading || inspectingAppId !== null}>
    <div className="flex flex-wrap items-center justify-between gap-3">
      <div>
        <h2>Recruitment pipeline</h2>
        <p className="mt-1 text-xs text-text-secondary">Manual stage transitions only. Workflow fields exclude candidate personal identifiers.</p>
      </div>
      <Button variant="secondary" disabled={loading || appsLoading || busyAction !== null || inspectingAppId !== null} onClick={() => void loadAll(true)}>
        Reload pipeline
      </Button>
    </div>

    {notice && <div className="mt-3"><AlertBanner tone="success">{notice}</AlertBanner></div>}
    {error && <div className="mt-3"><AlertBanner tone="error">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <span>{error}</span>
        {needsReload && (
          <Button variant="secondary" disabled={loading || appsLoading || busyAction !== null || inspectingAppId !== null} onClick={() => void loadAll(true)}>
            Reload pipeline
          </Button>
        )}
      </div>
    </AlertBanner></div>}

    <DashboardKpiGrid counts={counts} loading={loading} emptyText="No pipeline summary available yet." />

    {detailError && <div className="mt-3"><AlertBanner tone="error">{detailError}</AlertBanner></div>}
    {selectedApp && (
      <section ref={detailPanelRef} tabIndex={-1} aria-labelledby="rec-selected-app-heading"
        className="mt-4 grid min-w-0 gap-2 rounded-r-md border border-violet-dark bg-surface-subtle p-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="min-w-0">
            <h3 id="rec-selected-app-heading" className="font-semibold">Application detail</h3>
            <p className="break-all font-mono text-xs text-text-secondary">{selectedApp.applicationId}</p>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <StatusBadge status={selectedApp.stage} />
            {selectedApp.subjectRevoked && <StatusBadge status="REVOKED" />}
            <Button variant="secondary" onClick={() => resetDetails(true)}>Close details</Button>
          </div>
        </div>
        <p className="min-w-0 break-all text-xs text-text-secondary">
          Job: {jobTitles.get(selectedApp.jobId) ?? selectedApp.jobId} · Submitted {selectedApp.submittedAt}
        </p>
        {selectedApp.subjectRevoked && (
          <p className="text-xs font-medium text-warning-text">Application history is frozen (candidate revoked). Read-only.</p>
        )}
        {selectedApp.history.length > 0 && (
          <ol className="mt-1 grid gap-1 border-t border-border pt-2 pl-4 text-xs">
            {selectedApp.history.map(ev => (
              <li key={ev.revision}>
                {ev.priorStage ? `${ev.priorStage} → ` : ''}{ev.stage} ({ev.actorKind}) · {ev.occurredAt}
              </li>
            ))}
          </ol>
        )}
      </section>
    )}

    <div className="mt-5 flex flex-wrap items-center justify-between gap-3 border-t border-border pt-4">
      <div className="flex min-w-0 flex-wrap items-center gap-2">
        <label htmlFor="rec-job-filter" className="text-sm font-medium">Job</label>
        <select id="rec-job-filter" className="min-h-11 min-w-0 max-w-full rounded-r-sm border border-border-strong px-3 py-2 text-sm"
          disabled={loading || appsLoading || busyAction !== null || inspectingAppId !== null}
          value={jobFilter}
          onChange={e => {
            const prev = { jobId: jobFilter, stage: stageFilter }
            const nextJob = e.target.value
            setJobFilter(nextJob)
            void loadApplications(companyId, nextJob, stageFilter, undefined, true, prev)
          }}>
          <option value="">All company jobs</option>
          {jobs.map(j => <option key={j.jobId} value={j.jobId}>{j.title}</option>)}
        </select>

        <label htmlFor="rec-stage-filter" className="text-sm font-medium">Stage</label>
        <select id="rec-stage-filter" className="min-h-11 min-w-0 max-w-full rounded-r-sm border border-border-strong px-3 py-2 text-sm"
          disabled={loading || appsLoading || busyAction !== null || inspectingAppId !== null}
          value={stageFilter}
          onChange={e => {
            const prev = { jobId: jobFilter, stage: stageFilter }
            const nextStage = e.target.value
            setStageFilter(nextStage)
            void loadApplications(companyId, jobFilter, nextStage, undefined, true, prev)
          }}>
          <option value="">All stages</option>
          {STAGES.map(s => <option key={s} value={s}>{s}</option>)}
        </select>
      </div>
      <div className="flex items-center gap-2">
        {appHasPrior && (
          <Button variant="secondary" disabled={loading || appsLoading || busyAction !== null || inspectingAppId !== null}
            onClick={() => void loadApplications(companyId, jobFilter, stageFilter, undefined, true)}>
            First pipeline page
          </Button>
        )}
        {appCursor && (
          <Button variant="secondary" disabled={loading || appsLoading || busyAction !== null || inspectingAppId !== null}
            onClick={() => void loadApplications(companyId, jobFilter, stageFilter, appCursor, true)}>
            Next pipeline page
          </Button>
        )}
      </div>
    </div>

    {loading || appsLoading ? <p className="mt-3" aria-busy="true">Loading applications…</p>
      : applications.length === 0 ? (
        <p className="mt-3 text-text-secondary">
          {appHasPrior ? 'No applications on this page.' : 'No applications match the current filters.'}
        </p>
      ) : (
        <ul className="mt-4 grid gap-3">
          {applications.map(app => {
            const history = Array.isArray(app.history) ? app.history : []
            const actions = app.subjectRevoked ? [] : (LEGAL_NEXT[app.stage] ?? [])
            const jobLabel = jobTitles.get(app.jobId) ?? `Job ${app.jobId.slice(0, 8)}…`
            return (
              <li key={app.applicationId} className="grid min-w-0 gap-2 rounded-r-sm border border-border p-3">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="min-w-0">
                    <span className="font-medium">{jobLabel}</span>
                    <span className="ml-2 font-mono text-xs text-text-secondary">
                      App {app.applicationId.slice(0, 8)}…{app.applicationId.slice(-4)}
                    </span>
                  </div>
                  <div className="flex flex-wrap items-center gap-2">
                    <StatusBadge status={app.stage} />
                    {app.subjectRevoked && <StatusBadge status="REVOKED" />}
                    <Button variant="secondary"
                      loading={inspectingAppId === app.applicationId}
                      disabled={loading || appsLoading || busyAction !== null || inspectingAppId !== null}
                      aria-label={`Inspect application ${app.applicationId}`}
                      onClick={e => void inspectApplication(app.applicationId, e.currentTarget)}>
                      Inspect details
                    </Button>
                  </div>
                </div>
                <p className="text-xs text-text-secondary">Submitted {app.submittedAt}</p>
                {app.subjectRevoked ? (
                  <p className="text-xs font-medium text-warning-text">
                    Application history is frozen (candidate revoked). Read-only.
                  </p>
                ) : actions.length > 0 ? (
                  <div className="flex flex-wrap items-center gap-2 pt-1">
                    {actions.map(action => {
                      const isThisLoading = busyAction?.appId === app.applicationId && busyAction.stage === action.stage
                      return (
                        <Button key={action.stage} variant={action.variant}
                          loading={isThisLoading}
                          disabled={loading || appsLoading || busyAction !== null || inspectingAppId !== null}
                          aria-label={`${action.label} application ${app.applicationId}`}
                          onClick={() => void moveStage(app, action.stage)}>
                          {action.label}
                        </Button>
                      )
                    })}
                  </div>
                ) : (
                  <p className="text-xs text-text-secondary">Terminal stage — no further transitions.</p>
                )}
                {history.length > 0 && (
                  <details className="text-xs">
                    <summary className="cursor-pointer font-medium">Stage history ({history.length})</summary>
                    <ol className="mt-2 grid gap-1 pl-4">
                      {history.map(ev => (
                        <li key={ev.revision}>
                          {ev.priorStage ? `${ev.priorStage} → ` : ''}{ev.stage} ({ev.actorKind}) · {ev.occurredAt}
                        </li>
                      ))}
                    </ol>
                  </details>
                )}
              </li>
            )
          })}
        </ul>
      )}
  </Card>
}
