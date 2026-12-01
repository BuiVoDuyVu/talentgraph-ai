import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { AlertBanner } from '../../components/ui/AlertBanner'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { StatusBadge } from '../../components/ui/StatusBadge'
import { TechnicalDetailsDrawer } from '../../components/ui/TechnicalDetailsDrawer'
import {
  ApiFailure,
  apiFetchWithMeta,
  type EmploymentType,
  type ExperienceBand,
  type JobPublic,
  type Page,
} from '../../lib/api'

type FilterState = {
  query: string
  location: string
  experienceBand: string
  employmentType: string
}

const EMPTY: FilterState = { query: '', location: '', experienceBand: '', employmentType: '' }
const BANDS: ExperienceBand[] = ['ENTRY', 'MID', 'SENIOR']
const TYPES: EmploymentType[] = ['INTERN', 'FULL_TIME', 'PART_TIME', 'CONTRACT']

export function PublicJobDirectory() {
  const [jobs, setJobs] = useState<JobPublic[]>([])
  const [activeCursor, setActiveCursor] = useState<string | undefined>(undefined)
  const [nextCursor, setNextCursor] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [correlationId, setCorrelationId] = useState<string | null>(null)
  const [filters, setFilters] = useState<FilterState>(EMPTY)
  const [applied, setApplied] = useState<FilterState>(EMPTY)
  const seqRef = useRef(0)

  const loadJobs = useCallback(async (active: FilterState, cursor?: string) => {
    const seq = ++seqRef.current
    setLoading(true); setError(''); setCorrelationId(null)
    setActiveCursor(cursor)
    try {
      const qs = new URLSearchParams({ limit: '20' })
      if (active.query.trim()) qs.set('query', active.query.trim())
      if (active.location.trim()) qs.set('location', active.location.trim())
      if (active.experienceBand) qs.set('experienceBand', active.experienceBand)
      if (active.employmentType) qs.set('employmentType', active.employmentType)
      if (cursor) qs.set('cursor', cursor)
      const { data, correlationId: cid } = await apiFetchWithMeta<Page<JobPublic>>(`jobs?${qs.toString()}`, { method: 'GET' })
      if (seq !== seqRef.current) return
      setCorrelationId(cid)
      setJobs(Array.isArray(data?.items) ? data.items : [])
      setNextCursor(data?.page?.nextCursor ?? null)
    } catch (failure) {
      if (seq !== seqRef.current) return
      const res = failure instanceof ApiFailure ? failure : null
      setCorrelationId(res?.correlationId ?? null)
      if (res?.status === 503) {
        setError('Job directory is temporarily unavailable. Retry in a moment.')
      } else if (res?.status === 400 && res.detail?.errorCode === 'INVALID_CURSOR') {
        setError('This page cursor is no longer valid. Return to the first page and search again.')
      } else if (res?.status === 422) {
        setError('Check your filter values and try again.')
      } else {
        setError('Could not load published jobs.')
      }
    } finally {
      if (seq === seqRef.current) setLoading(false)
    }
  }, [])

  useEffect(() => {
    void loadJobs(EMPTY)
    return () => { seqRef.current++ }
  }, [loadJobs])

  function applyFilters(event: FormEvent) {
    event.preventDefault()
    const next = { ...filters }
    setApplied(next)
    void loadJobs(next)
  }

  function clearFilters() {
    setFilters(EMPTY)
    setApplied(EMPTY)
    void loadJobs(EMPTY)
  }

  return <div className="grid gap-6">
    <h1>Job directory</h1>
    <Card>
      <form onSubmit={applyFilters} noValidate className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
        <div className="grid gap-1">
          <label htmlFor="browse-query" className="text-xs font-medium">Keyword</label>
          <input id="browse-query" className="rounded-r-sm border border-border-strong px-3 py-2 text-sm"
            placeholder="Java, PostgreSQL, Intern…" value={filters.query}
            onChange={e => setFilters(prev => ({ ...prev, query: e.target.value }))} />
        </div>
        <div className="grid gap-1">
          <label htmlFor="browse-location" className="text-xs font-medium">Location</label>
          <input id="browse-location" className="rounded-r-sm border border-border-strong px-3 py-2 text-sm"
            placeholder="Ho Chi Minh City" value={filters.location}
            onChange={e => setFilters(prev => ({ ...prev, location: e.target.value }))} />
        </div>
        <div className="grid gap-1">
          <label htmlFor="browse-band" className="text-xs font-medium">Experience band</label>
          <select id="browse-band" className="rounded-r-sm border border-border-strong px-3 py-2 text-sm"
            value={filters.experienceBand} onChange={e => setFilters(prev => ({ ...prev, experienceBand: e.target.value }))}>
            <option value="">Any band</option>
            {BANDS.map(b => <option key={b} value={b}>{b}</option>)}
          </select>
        </div>
        <div className="grid gap-1">
          <label htmlFor="browse-employment" className="text-xs font-medium">Employment type</label>
          <select id="browse-employment" className="rounded-r-sm border border-border-strong px-3 py-2 text-sm"
            value={filters.employmentType} onChange={e => setFilters(prev => ({ ...prev, employmentType: e.target.value }))}>
            <option value="">Any type</option>
            {TYPES.map(t => <option key={t} value={t}>{t}</option>)}
          </select>
        </div>
        <div className="flex flex-wrap items-center gap-2 sm:col-span-2 lg:col-span-4">
          <Button type="submit" disabled={loading}>Search jobs</Button>
          <Button type="button" variant="secondary" disabled={loading} onClick={clearFilters}>Clear</Button>
        </div>
      </form>
    </Card>

    {loading ? <Card aria-busy="true"><p>Loading published jobs…</p></Card>
      : error ? <Card>
          <AlertBanner tone="error">{error}</AlertBanner>
          <div className="mt-4 flex flex-wrap gap-2">
            <Button onClick={() => void loadJobs(applied, activeCursor)}>Retry</Button>
            {activeCursor && <Button variant="secondary" onClick={() => void loadJobs(applied)}>First page</Button>}
          </div>
        </Card>
      : jobs.length === 0 ? <Card>
          <h2>No published jobs found</h2>
          <p className="mt-2 text-text-secondary">Adjust your keyword or filters, or check back after new listings are cleared and published.</p>
        </Card>
      : <>
          <ul className="grid gap-4">
            {jobs.map(job => <li key={job.jobId}>
              <Card>
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div className="grid gap-1">
                    <h2 className="text-lg font-semibold">
                      <Link className="text-violet-dark underline" to={`/jobs/${job.jobId}`}>{job.title}</Link>
                    </h2>
                    <p className="text-sm text-text-secondary">{job.location} · Published {job.publishedAt}</p>
                  </div>
                  <div className="flex flex-wrap items-center gap-2">
                    <StatusBadge status={job.experienceBand} />
                    <StatusBadge status={job.employmentType} />
                  </div>
                </div>
                <p className="mt-3 whitespace-pre-line text-sm">{job.description}</p>
              </Card>
            </li>)}
          </ul>
          {(activeCursor || nextCursor) && (
            <nav aria-label="Job directory pagination" className="flex flex-wrap items-center gap-2">
              {activeCursor && <Button variant="secondary" disabled={loading} onClick={() => void loadJobs(applied)}>First page</Button>}
              {nextCursor && <Button variant="secondary" disabled={loading} onClick={() => void loadJobs(applied, nextCursor)}>Next page</Button>}
            </nav>
          )}
        </>}
    {correlationId && <TechnicalDetailsDrawer correlationId={correlationId} />}
  </div>
}
