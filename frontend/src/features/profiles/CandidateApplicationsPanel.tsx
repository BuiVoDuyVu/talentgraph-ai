import { useCallback, useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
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
  type JobPublic,
  type Page,
} from '../../lib/api'
import { useAuth } from '../auth/AuthProvider'

const STAGES: ApplicationStage[] = ['SUBMITTED', 'IN_REVIEW', 'OFFERED', 'REJECTED']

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

function describeActivityError(failure: unknown, fallback: string): string {
  const res = failure instanceof ApiFailure ? failure : null
  if (res?.status === 409 && res.detail?.errorCode === 'INVALID_STATE') {
    return 'Your candidate profile is no longer active. Reload the workspace to check your profile state.'
  }
  if (res?.status === 400 && res.detail?.errorCode === 'INVALID_CURSOR') {
    return 'That page cursor is no longer valid. Reload from the first page.'
  }
  return fallback
}

export function CandidateApplicationsPanel({
  onCorrelationId,
}: {
  onCorrelationId?: (cid: string | null) => void
}) {
  const { authedFetchWithMeta } = useAuth()
  const [counts, setCounts] = useState<DashboardCounts | null>(null)
  const [savedJobs, setSavedJobs] = useState<JobPublic[]>([])
  const [savedCursor, setSavedCursor] = useState<string | null>(null)
  const [savedHasPrior, setSavedHasPrior] = useState(false)
  const [applications, setApplications] = useState<ApplicationView[]>([])
  const [appCursor, setAppCursor] = useState<string | null>(null)
  const [appHasPrior, setAppHasPrior] = useState(false)
  const [stageFilter, setStageFilter] = useState('')
  const [loading, setLoading] = useState(true)
  const [savedLoading, setSavedLoading] = useState(false)
  const [appsLoading, setAppsLoading] = useState(false)
  const [busyJobId, setBusyJobId] = useState<string | null>(null)
  const [inspectingAppId, setInspectingAppId] = useState<string | null>(null)
  const [selectedApp, setSelectedApp] = useState<ApplicationView | null>(null)
  const [detailError, setDetailError] = useState('')
  const [error, setError] = useState('')

  const allSeqRef = useRef(0)
  const savedSeqRef = useRef(0)
  const appsSeqRef = useRef(0)
  const detailSeqRef = useRef(0)
  const mountedRef = useRef(true)
  const stageRef = useRef(stageFilter)
  stageRef.current = stageFilter
  const onCidRef = useRef(onCorrelationId)
  onCidRef.current = onCorrelationId
  const detailPanelRef = useRef<HTMLElement | null>(null)
  const lastInspectTriggerRef = useRef<HTMLButtonElement | null>(null)
  const pendingFocusRestoreRef = useRef(false)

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

  const loadSaved = useCallback(async (cursor?: string, standalone = false) => {
    const seq = ++savedSeqRef.current
    if (standalone) {
      setSavedLoading(true)
      setError('')
    }
    try {
      const qs = new URLSearchParams({ limit: '20' })
      if (cursor) qs.set('cursor', cursor)
      const { data: page, correlationId: cid } = await authedFetchWithMeta<Page<JobPublic>>(
        `saved-jobs?${qs.toString()}`,
        { method: 'GET' },
      )
      if (seq !== savedSeqRef.current) return
      if (cid) onCidRef.current?.(cid)
      setSavedJobs(Array.isArray(page?.items) ? page.items : [])
      setSavedCursor(page?.page?.nextCursor ?? null)
      setSavedHasPrior(Boolean(cursor))
    } catch (failure) {
      if (seq !== savedSeqRef.current) return
      const res = failure instanceof ApiFailure ? failure : null
      if (res?.correlationId) onCidRef.current?.(res.correlationId)
      if (res?.status === 400 && res.detail?.errorCode === 'INVALID_CURSOR') {
        setSavedCursor(null)
        setSavedHasPrior(false)
      }
      if (standalone) {
        setError(describeActivityError(failure, 'Could not load saved jobs.'))
      } else {
        throw failure
      }
    } finally {
      if (standalone && seq === savedSeqRef.current) setSavedLoading(false)
    }
  }, [authedFetchWithMeta])

  const loadApplications = useCallback(async (
    stage: string,
    cursor?: string,
    standalone = false,
    previousStage?: string,
  ) => {
    const seq = ++appsSeqRef.current
    if (standalone) {
      resetDetails(false)
      setAppsLoading(true)
      setError('')
    }
    try {
      const qs = new URLSearchParams({ limit: '20' })
      if (stage) qs.set('stage', stage)
      if (cursor) qs.set('cursor', cursor)
      const { data: page, correlationId: cid } = await authedFetchWithMeta<Page<ApplicationView>>(
        `me/applications?${qs.toString()}`,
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
      if (previousStage !== undefined) {
        setStageFilter(previousStage)
      }
      if (res?.status === 400 && res.detail?.errorCode === 'INVALID_CURSOR') {
        setAppCursor(null)
        setAppHasPrior(false)
      }
      if (standalone) {
        setError(describeActivityError(failure, 'Could not load applications.'))
      } else {
        throw failure
      }
    } finally {
      if (standalone && seq === appsSeqRef.current) setAppsLoading(false)
    }
  }, [authedFetchWithMeta, resetDetails])

  const loadAll = useCallback(async () => {
    const seq = ++allSeqRef.current
    resetDetails(false)
    setLoading(true)
    setError('')
    try {
      const [dashRes] = await Promise.all([
        authedFetchWithMeta<DashboardCounts>('me/dashboard', { method: 'GET' }),
        loadSaved(undefined, false),
        loadApplications(stageRef.current, undefined, false),
      ])
      if (seq !== allSeqRef.current) return
      if (dashRes.correlationId) onCidRef.current?.(dashRes.correlationId)
      setCounts(isValidDashboardCounts(dashRes.data) ? dashRes.data : null)
    } catch (failure) {
      if (seq !== allSeqRef.current) return
      const res = failure instanceof ApiFailure ? failure : null
      if (res?.correlationId) onCidRef.current?.(res.correlationId)
      setError(describeActivityError(failure, 'Could not load saved jobs and application activity.'))
    } finally {
      if (seq === allSeqRef.current) setLoading(false)
    }
  }, [authedFetchWithMeta, loadApplications, loadSaved, resetDetails])

  useEffect(() => {
    mountedRef.current = true
    void loadAll()
    return () => {
      mountedRef.current = false
      allSeqRef.current++
      savedSeqRef.current++
      appsSeqRef.current++
      detailSeqRef.current++
    }
  }, [loadAll])

  async function inspectApplication(applicationId: string, trigger?: HTMLButtonElement | null) {
    if (inspectingAppId !== null || loading || appsLoading) return
    if (trigger) lastInspectTriggerRef.current = trigger
    const seq = ++detailSeqRef.current
    setInspectingAppId(applicationId)
    setDetailError('')
    try {
      const { data: detail, correlationId: cid } = await authedFetchWithMeta<ApplicationView>(
        `me/applications/${encodeURIComponent(applicationId)}`,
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
      setDetailError(res?.status === 404
        ? 'That application is no longer available.'
        : describeActivityError(failure, 'Could not load application details.'))
    } finally {
      if (seq === detailSeqRef.current) setInspectingAppId(null)
    }
  }

  async function removeSaved(jobId: string) {
    const seq = ++savedSeqRef.current
    setBusyJobId(jobId)
    setError('')
    try {
      const { correlationId: cid } = await authedFetchWithMeta<void>(`saved-jobs/${encodeURIComponent(jobId)}`, { method: 'DELETE' })
      if (seq !== savedSeqRef.current) return
      if (cid) onCidRef.current?.(cid)
      setSavedJobs(prev => prev.filter(j => j.jobId !== jobId))
    } catch (failure) {
      if (seq !== savedSeqRef.current) return
      const res = failure instanceof ApiFailure ? failure : null
      if (res?.correlationId) onCidRef.current?.(res.correlationId)
      setError(describeActivityError(failure, 'Could not remove saved job.'))
    } finally {
      if (mountedRef.current) setBusyJobId(null)
    }
  }

  return <div className="grid gap-6">
    {error && <AlertBanner tone="error">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <span>{error}</span>
        <Button variant="secondary" disabled={loading || savedLoading || appsLoading || busyJobId !== null || inspectingAppId !== null} onClick={() => void loadAll()}>
          Retry activity
        </Button>
      </div>
    </AlertBanner>}

    <Card id="cand-dashboard" aria-busy={loading}>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2>Application summary</h2>
          <p className="mt-1 text-xs text-text-secondary">Live stage counts derived from your committed applications.</p>
        </div>
        <Button variant="secondary" disabled={loading || savedLoading || appsLoading || busyJobId !== null || inspectingAppId !== null} onClick={() => void loadAll()}>
          Refresh activity
        </Button>
      </div>
      <DashboardKpiGrid counts={counts} loading={loading} emptyText="No application summary available yet." />
    </Card>

    <Card id="cand-saved" aria-busy={loading || savedLoading}>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2>Saved jobs</h2>
        <div className="flex items-center gap-2">
          {savedHasPrior && <Button variant="secondary" disabled={loading || savedLoading || busyJobId !== null} onClick={() => void loadSaved(undefined, true)}>First saved page</Button>}
          {savedCursor && <Button variant="secondary" disabled={loading || savedLoading || busyJobId !== null} onClick={() => void loadSaved(savedCursor, true)}>Next saved page</Button>}
        </div>
      </div>
      {loading || savedLoading ? <p className="mt-3" aria-busy="true">Loading saved jobs…</p>
        : savedJobs.length === 0 ? (
          savedHasPrior
            ? <p className="mt-3 text-text-secondary">No saved jobs on this page.</p>
            : <p className="mt-3 text-text-secondary">No visible saved jobs yet. <Link className="text-violet-dark underline" to="/">Browse published jobs</Link>.</p>
        )
        : <ul className="mt-4 grid gap-3">
            {savedJobs.map(job => (
              <li key={job.jobId} className="flex flex-wrap items-center justify-between gap-3 rounded-r-sm border border-border p-3">
                <div className="min-w-0">
                  <Link className="font-medium text-violet-dark underline" to={`/jobs/${encodeURIComponent(job.jobId)}`}>{job.title}</Link>
                  <p className="text-xs text-text-secondary">{job.location}</p>
                </div>
                <Button variant="secondary" loading={busyJobId === job.jobId}
                  disabled={loading || savedLoading || (busyJobId !== null && busyJobId !== job.jobId)}
                  aria-label={`Remove saved ${job.title}`}
                  onClick={() => void removeSaved(job.jobId)}>Remove</Button>
              </li>
            ))}
          </ul>}
    </Card>

    <Card id="cand-applications" aria-busy={loading || appsLoading || inspectingAppId !== null}>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2>My applications</h2>
        <div className="flex flex-wrap items-center gap-2">
          <label htmlFor="cand-stage-filter" className="text-sm font-medium">Stage</label>
          <select id="cand-stage-filter" className="min-h-11 min-w-0 max-w-full rounded-r-sm border border-border-strong px-3 py-2 text-sm"
            disabled={loading || appsLoading || inspectingAppId !== null}
            value={stageFilter}
            onChange={e => {
              const prev = stageFilter
              const next = e.target.value
              setStageFilter(next)
              void loadApplications(next, undefined, true, prev)
            }}>
            <option value="">All stages</option>
            {STAGES.map(s => <option key={s} value={s}>{s}</option>)}
          </select>
          {appHasPrior && <Button variant="secondary" disabled={loading || appsLoading || inspectingAppId !== null} onClick={() => void loadApplications(stageFilter, undefined, true)}>First page</Button>}
          {appCursor && <Button variant="secondary" disabled={loading || appsLoading || inspectingAppId !== null} onClick={() => void loadApplications(stageFilter, appCursor, true)}>Next page</Button>}
        </div>
      </div>
      {detailError && <div className="mt-3"><AlertBanner tone="error">{detailError}</AlertBanner></div>}
      {selectedApp && (
        <section ref={detailPanelRef} tabIndex={-1} aria-labelledby="cand-selected-app-heading"
          className="mt-4 grid min-w-0 gap-2 rounded-r-md border border-violet-dark bg-surface-subtle p-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="min-w-0">
              <h3 id="cand-selected-app-heading" className="font-semibold">Application detail</h3>
              <p className="break-all font-mono text-xs text-text-secondary">{selectedApp.applicationId}</p>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <StatusBadge status={selectedApp.stage} />
              <Button variant="secondary" onClick={() => resetDetails(true)}>Close details</Button>
            </div>
          </div>
          <p className="min-w-0 text-xs text-text-secondary">
            Job: <Link className="break-all font-mono text-violet-dark underline" to={`/jobs/${encodeURIComponent(selectedApp.jobId)}`}>{selectedApp.jobId}</Link>
            {' · '}Submitted {selectedApp.submittedAt}
          </p>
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
      {loading || appsLoading ? <p className="mt-3" aria-busy="true">Loading applications…</p>
        : applications.length === 0 ? (
          appHasPrior
            ? <p className="mt-3 text-text-secondary">No applications on this page.</p>
            : <p className="mt-3 text-text-secondary">No applications in this view yet. <Link className="text-violet-dark underline" to="/">Browse published jobs</Link>.</p>
        )
        : <ul className="mt-4 grid gap-3">
            {applications.map(app => {
              const history = Array.isArray(app.history) ? app.history : []
              return (
                <li key={app.applicationId} className="grid min-w-0 gap-2 rounded-r-sm border border-border p-3">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <Link className="font-mono text-sm text-violet-dark underline" to={`/jobs/${encodeURIComponent(app.jobId)}`}>Job {app.jobId.slice(0, 8)}…</Link>
                    <div className="flex flex-wrap items-center gap-2">
                      <StatusBadge status={app.stage} />
                      <Button variant="secondary"
                        loading={inspectingAppId === app.applicationId}
                        disabled={loading || appsLoading || inspectingAppId !== null}
                        aria-label={`Inspect application ${app.applicationId}`}
                        onClick={e => void inspectApplication(app.applicationId, e.currentTarget)}>
                        Inspect details
                      </Button>
                    </div>
                  </div>
                  <p className="text-xs text-text-secondary">Submitted {app.submittedAt}</p>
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
          </ul>}
    </Card>
  </div>
}
