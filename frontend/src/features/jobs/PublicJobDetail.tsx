import { useCallback, useEffect, useRef, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { AlertBanner } from '../../components/ui/AlertBanner'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { StatusBadge } from '../../components/ui/StatusBadge'
import { TechnicalDetailsDrawer } from '../../components/ui/TechnicalDetailsDrawer'
import {
  ApiFailure,
  apiFetchWithMeta,
  type ApplicationView,
  type CompanyPublic,
  type JobPublic,
  type Page,
} from '../../lib/api'
import { useAuth } from '../auth/AuthProvider'

export function PublicJobDetail() {
  const { jobId } = useParams<{ jobId: string }>()
  const { actor, authedFetchWithMeta } = useAuth()
  const [job, setJob] = useState<JobPublic | null>(null)
  const [company, setCompany] = useState<CompanyPublic | null>(null)
  const [loading, setLoading] = useState(true)
  const [notFound, setNotFound] = useState(false)
  const [error, setError] = useState('')
  const [correlationId, setCorrelationId] = useState<string | null>(null)
  const [loadGeneration, setLoadGeneration] = useState(0)
  const seqRef = useRef(0)
  const candidateSeqRef = useRef(0)

  const [saved, setSaved] = useState(false)
  const [applied, setApplied] = useState<ApplicationView | null>(null)
  const [saving, setSaving] = useState(false)
  const [applying, setApplying] = useState(false)
  const [actionNotice, setActionNotice] = useState('')
  const [actionError, setActionError] = useState('')
  const [revisionStale, setRevisionStale] = useState(false)
  const [showWorkspaceLink, setShowWorkspaceLink] = useState(false)
  const intentKeyRef = useRef<{ jobId: string; rev: number; key: string } | null>(null)

  const load = useCallback(async () => {
    if (!jobId) return
    const seq = ++seqRef.current
    candidateSeqRef.current++
    setLoading(true)
    setError('')
    setNotFound(false)
    setRevisionStale(false)
    setActionError('')
    setActionNotice('')
    setShowWorkspaceLink(false)
    setSaving(false)
    setApplying(false)
    setCorrelationId(null)
    try {
      const { data, correlationId: cid } = await apiFetchWithMeta<JobPublic>(`jobs/${encodeURIComponent(jobId)}`, { method: 'GET' })
      if (seq !== seqRef.current) return
      setCorrelationId(cid)
      if (!data || typeof data.title !== 'string') {
        setNotFound(true); setJob(null); setCompany(null)
        return
      }
      const compRes = await apiFetchWithMeta<CompanyPublic>(`companies/${encodeURIComponent(data.companyId)}`, { method: 'GET' })
      if (seq !== seqRef.current) return
      setJob({ ...data, requirements: Array.isArray(data.requirements) ? data.requirements : [] })
      setCompany(compRes.data)
      setLoadGeneration(g => g + 1)
    } catch (failure) {
      if (seq !== seqRef.current) return
      const res = failure instanceof ApiFailure ? failure : null
      setCorrelationId(res?.correlationId ?? null)
      if (res?.status === 404 || res?.status === 400) {
        setJob(null); setCompany(null); setNotFound(true)
      } else {
        setJob(null); setCompany(null)
        setError('Could not load job details. Try again.')
      }
    } finally {
      if (seq === seqRef.current) setLoading(false)
    }
  }, [jobId])

  useEffect(() => {
    setJob(null)
    setCompany(null)
  }, [jobId])

  useEffect(() => {
    candidateSeqRef.current++
    setSaved(false)
    setApplied(null)
    setSaving(false)
    setApplying(false)
    setActionNotice('')
    setActionError('')
    setRevisionStale(false)
    setShowWorkspaceLink(false)
    intentKeyRef.current = null
  }, [jobId, actor?.accountId])

  useEffect(() => {
    void load()
    return () => {
      seqRef.current++
      candidateSeqRef.current++
    }
  }, [load])

  useEffect(() => {
    if (!job || job.jobId !== jobId || actor?.role !== 'CANDIDATE') return
    const lSeq = seqRef.current
    const hSeq = ++candidateSeqRef.current
    const activeJobId = job.jobId
    void (async () => {
      const [savedRes, appsRes] = await Promise.allSettled([
        authedFetchWithMeta<Page<JobPublic>>('saved-jobs?limit=100', { method: 'GET' }),
        authedFetchWithMeta<Page<ApplicationView>>('me/applications?limit=100', { method: 'GET' }),
      ])
      if (lSeq !== seqRef.current || hSeq !== candidateSeqRef.current) return
      if (savedRes.status === 'fulfilled' && Array.isArray(savedRes.value.data?.items)) {
        setSaved(savedRes.value.data.items.some(item => item.jobId === activeJobId))
      }
      if (appsRes.status === 'fulfilled' && Array.isArray(appsRes.value.data?.items)) {
        const existing = appsRes.value.data.items.find(
          item => item.jobId === activeJobId && typeof item.applicationId === 'string' && typeof item.stage === 'string',
        ) ?? null
        setApplied(existing)
      }
    })()
  }, [job, jobId, loadGeneration, actor?.accountId, actor?.role, authedFetchWithMeta])

  async function toggleSave() {
    if (!job || saving || applying) return
    const lSeq = seqRef.current
    const mSeq = ++candidateSeqRef.current
    setSaving(true); setActionError(''); setActionNotice(''); setShowWorkspaceLink(false)
    const nextSaved = !saved
    try {
      const { correlationId: cid } = await authedFetchWithMeta<void>(`saved-jobs/${encodeURIComponent(job.jobId)}`, {
        method: nextSaved ? 'PUT' : 'DELETE',
      })
      if (lSeq !== seqRef.current || mSeq !== candidateSeqRef.current) return
      if (cid) setCorrelationId(cid)
      setSaved(nextSaved)
      setActionNotice(nextSaved ? 'Job saved to your candidate workspace.' : 'Job removed from your saved list.')
    } catch (failure) {
      if (lSeq !== seqRef.current || mSeq !== candidateSeqRef.current) return
      const res = failure instanceof ApiFailure ? failure : null
      setCorrelationId(res?.correlationId ?? null)
      if (res?.status === 409 && res.detail?.errorCode === 'INVALID_STATE') {
        setShowWorkspaceLink(true)
        setActionError('Create your synthetic candidate profile before saving jobs.')
      } else if (res?.status === 404) {
        setActionError('This job is no longer available to save.')
      } else {
        setActionError('Could not update saved job state.')
      }
    } finally {
      if (lSeq === seqRef.current && mSeq === candidateSeqRef.current) setSaving(false)
    }
  }

  async function submitApplication() {
    if (!job || saving || applying || Boolean(applied) || revisionStale) return
    const lSeq = seqRef.current
    const mSeq = ++candidateSeqRef.current
    setApplying(true); setActionError(''); setActionNotice(''); setRevisionStale(false); setShowWorkspaceLink(false)
    if (!intentKeyRef.current || intentKeyRef.current.jobId !== job.jobId || intentKeyRef.current.rev !== job.contentRevision) {
      intentKeyRef.current = { jobId: job.jobId, rev: job.contentRevision, key: crypto.randomUUID() }
    }
    try {
      const { data: app, correlationId: cid } = await authedFetchWithMeta<ApplicationView>(`jobs/${encodeURIComponent(job.jobId)}/applications`, {
        method: 'POST',
        idempotencyKey: intentKeyRef.current.key,
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ contentRevision: job.contentRevision }),
      })
      if (lSeq !== seqRef.current || mSeq !== candidateSeqRef.current) return
      if (cid) setCorrelationId(cid)
      if (app && typeof app.applicationId === 'string' && typeof app.stage === 'string') {
        setApplied(app)
        setActionNotice('Application submitted and recorded in your history.')
      } else {
        setActionError('Received an unexpected application response. Check your candidate workspace.')
        setShowWorkspaceLink(true)
      }
    } catch (failure) {
      if (lSeq !== seqRef.current || mSeq !== candidateSeqRef.current) return
      const res = failure instanceof ApiFailure ? failure : null
      setCorrelationId(res?.correlationId ?? null)
      if (res?.status === 409 && res.detail?.errorCode === 'INVALID_STATE') {
        setShowWorkspaceLink(true)
        setActionError('Create your synthetic candidate profile before applying.')
      } else if (res?.status === 409 && res.detail?.errorCode === 'REVISION_CONFLICT') {
        setRevisionStale(true)
        setActionError('This listing was updated after you opened it. Reload the job before applying.')
      } else if (res?.status === 409 && res.detail?.errorCode === 'INTENT_CONFLICT') {
        setShowWorkspaceLink(true)
        setActionError('You already submitted an application to this job with different intent. Check your candidate workspace.')
      } else if (res?.status === 404) {
        setActionError('This job is no longer open for new applications.')
      } else {
        setActionError('Could not submit application. Try again.')
      }
    } finally {
      if (lSeq === seqRef.current && mSeq === candidateSeqRef.current) setApplying(false)
    }
  }

  return <div className="grid gap-6">
    <div className="flex flex-wrap items-center justify-between gap-3">
      <h1>Job details</h1>
      <Link className="text-violet-dark underline" to="/">Back to job directory</Link>
    </div>

    {actionNotice && <AlertBanner tone="success">{actionNotice}</AlertBanner>}
    {actionError && <AlertBanner tone="error">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <span>{actionError}</span>
        {revisionStale && <Button variant="secondary" disabled={loading || saving || applying} onClick={() => void load()}>Reload job</Button>}
        {showWorkspaceLink && <Link className="underline" to="/candidate">Go to candidate workspace</Link>}
      </div>
    </AlertBanner>}

    {loading ? <Card aria-busy="true"><p>Loading job details…</p></Card>
      : notFound ? <Card>
          <h2>Listing unavailable</h2>
          <p className="mt-2 text-text-secondary">This job is not published, has been closed, or does not exist.</p>
        </Card>
      : error ? <Card>
          <AlertBanner tone="error">{error}</AlertBanner>
          <div className="mt-4"><Button onClick={() => void load()}>Retry</Button></div>
        </Card>
      : job && company && (
          <Card>
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div>
                <h2 className="text-xl font-semibold">{job.title}</h2>
                <p className="mt-1 text-sm text-text-secondary">{company.name} · {job.location}</p>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <StatusBadge status={job.experienceBand} />
                <StatusBadge status={job.employmentType} />
              </div>
            </div>
            {!actor && (
              <div className="mt-4 flex flex-wrap items-center justify-between gap-3 rounded-r-sm border border-lavender-border bg-lavender p-3 text-sm text-text-primary">
                <span>Sign in with a synthetic candidate account to save this job or submit an application.</span>
                <Link className="inline-flex min-h-11 items-center rounded-r-sm bg-violet px-4 font-medium text-surface hover:bg-violet-dark" to="/auth">
                  Sign in to apply
                </Link>
              </div>
            )}
            {actor && actor.role !== 'CANDIDATE' && (
              <p className="mt-4 rounded-r-sm border border-border bg-surface-subtle p-3 text-sm text-text-secondary">
                Signed in as {actor.role}. Job saving and applications are available to candidate accounts only.
              </p>
            )}
            {actor?.role === 'CANDIDATE' && (
              <div className="mt-4 flex flex-wrap items-center gap-3 border-y border-border py-3">
                <Button variant="primary" loading={applying} disabled={Boolean(applied) || revisionStale || saving || applying}
                  onClick={() => void submitApplication()}>
                  {applied ? 'Application submitted' : 'Apply to job'}
                </Button>
                <Button variant="secondary" loading={saving} disabled={saving || applying} onClick={() => void toggleSave()}>
                  {saved ? 'Remove saved job' : 'Save job'}
                </Button>
                {applied && (
                  <span className="flex items-center gap-2 text-sm">
                    <StatusBadge status={applied.stage} />
                    <Link className="text-violet-dark underline" to="/candidate">Track in workspace</Link>
                  </span>
                )}
              </div>
            )}
            <p className="mt-3 whitespace-pre-line text-sm text-text-secondary">{company.description}</p>
            <section className="mt-5 grid gap-2">
              <h3 className="font-semibold">Role description</h3>
              <p className="whitespace-pre-line text-sm">{job.description}</p>
            </section>
            <section className="mt-5 grid gap-2">
              <h3 className="font-semibold">Requirements</h3>
              <p className="whitespace-pre-line text-sm">{job.requirementsText}</p>
              {job.requirements.length > 0 && (
                <ul className="mt-2 grid gap-2">
                  {job.requirements.map((req, idx) => (
                    <li key={`${req.canonicalSkillId}-${idx}`} className="flex flex-wrap items-center gap-2 rounded-r-sm border border-border p-2 text-sm">
                      <StatusBadge status={req.priority} />
                      <span className="font-mono">{req.canonicalSkillId}</span>
                      <span className="text-text-secondary">({req.taxonomyVersion}{req.minimumLevel ? ` · ${req.minimumLevel}` : ''})</span>
                    </li>
                  ))}
                </ul>
              )}
            </section>
          </Card>
        )}
    {(job || correlationId) && (
      <TechnicalDetailsDrawer revision={job?.contentRevision} correlationId={correlationId ?? undefined} />
    )}
  </div>
}
