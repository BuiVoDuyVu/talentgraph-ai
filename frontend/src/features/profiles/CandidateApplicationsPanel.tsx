import { useCallback, useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { AlertBanner } from '../../components/ui/AlertBanner'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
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
  const [error, setError] = useState('')
  const allSeqRef = useRef(0)
  const savedSeqRef = useRef(0)
  const appsSeqRef = useRef(0)
  const mountedRef = useRef(true)
  const stageRef = useRef(stageFilter)
  stageRef.current = stageFilter
  const onCidRef = useRef(onCorrelationId)
  onCidRef.current = onCorrelationId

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
  }, [authedFetchWithMeta])

  const loadAll = useCallback(async () => {
    const seq = ++allSeqRef.current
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
      const dash = dashRes.data
      setCounts(dash && typeof dash.submitted === 'number' ? dash : null)
    } catch (failure) {
      if (seq !== allSeqRef.current) return
      const res = failure instanceof ApiFailure ? failure : null
      if (res?.correlationId) onCidRef.current?.(res.correlationId)
      setError(describeActivityError(failure, 'Could not load saved jobs and application activity.'))
    } finally {
      if (seq === allSeqRef.current) setLoading(false)
    }
  }, [authedFetchWithMeta, loadApplications, loadSaved])

  useEffect(() => {
    mountedRef.current = true
    void loadAll()
    return () => {
      mountedRef.current = false
      allSeqRef.current++
      savedSeqRef.current++
      appsSeqRef.current++
    }
  }, [loadAll])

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
        <Button variant="secondary" disabled={loading || savedLoading || appsLoading || busyJobId !== null} onClick={() => void loadAll()}>Retry activity</Button>
      </div>
    </AlertBanner>}

    <Card aria-busy={loading}>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2>Application summary</h2>
        <Button variant="secondary" disabled={loading || savedLoading || appsLoading || busyJobId !== null} onClick={() => void loadAll()}>Refresh activity</Button>
      </div>
      {loading ? <p className="mt-3" aria-busy="true">Loading application summary…</p>
        : counts ? (
          <dl className="mt-4 grid grid-cols-2 gap-3 sm:grid-cols-4">
            <div className="rounded-r-sm border border-border p-3"><dt className="text-xs text-text-secondary">Submitted</dt><dd className="text-xl font-semibold">{counts.submitted}</dd></div>
            <div className="rounded-r-sm border border-border p-3"><dt className="text-xs text-text-secondary">In review</dt><dd className="text-xl font-semibold">{counts.inReview}</dd></div>
            <div className="rounded-r-sm border border-border p-3"><dt className="text-xs text-text-secondary">Offered</dt><dd className="text-xl font-semibold">{counts.offered}</dd></div>
            <div className="rounded-r-sm border border-border p-3"><dt className="text-xs text-text-secondary">Rejected</dt><dd className="text-xl font-semibold">{counts.rejected}</dd></div>
          </dl>
        ) : <p className="mt-3 text-text-secondary">No application summary available yet.</p>}
    </Card>

    <Card aria-busy={loading || savedLoading}>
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
                <div>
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

    <Card aria-busy={loading || appsLoading}>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2>My applications</h2>
        <div className="flex flex-wrap items-center gap-2">
          <label htmlFor="cand-stage-filter" className="text-sm font-medium">Stage</label>
          <select id="cand-stage-filter" className="rounded-r-sm border border-border-strong px-3 py-2 text-sm"
            disabled={loading || appsLoading}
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
          {appHasPrior && <Button variant="secondary" disabled={loading || appsLoading} onClick={() => void loadApplications(stageFilter, undefined, true)}>First page</Button>}
          {appCursor && <Button variant="secondary" disabled={loading || appsLoading} onClick={() => void loadApplications(stageFilter, appCursor, true)}>Next page</Button>}
        </div>
      </div>
      {loading || appsLoading ? <p className="mt-3" aria-busy="true">Loading applications…</p>
        : applications.length === 0 ? <p className="mt-3 text-text-secondary">No applications in this view yet.</p>
        : <ul className="mt-4 grid gap-3">
            {applications.map(app => {
              const history = Array.isArray(app.history) ? app.history : []
              return (
                <li key={app.applicationId} className="grid gap-2 rounded-r-sm border border-border p-3">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <Link className="font-mono text-sm text-violet-dark underline" to={`/jobs/${encodeURIComponent(app.jobId)}`}>Job {app.jobId.slice(0, 8)}…</Link>
                    <StatusBadge status={app.stage} />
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
