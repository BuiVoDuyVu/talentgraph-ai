import { useCallback, useEffect, useRef, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { AlertBanner } from '../../components/ui/AlertBanner'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { StatusBadge } from '../../components/ui/StatusBadge'
import { TechnicalDetailsDrawer } from '../../components/ui/TechnicalDetailsDrawer'
import { ApiFailure, apiFetchWithMeta, type CompanyPublic, type JobPublic } from '../../lib/api'

export function PublicJobDetail() {
  const { jobId } = useParams<{ jobId: string }>()
  const [job, setJob] = useState<JobPublic | null>(null)
  const [company, setCompany] = useState<CompanyPublic | null>(null)
  const [loading, setLoading] = useState(true)
  const [notFound, setNotFound] = useState(false)
  const [error, setError] = useState('')
  const [correlationId, setCorrelationId] = useState<string | null>(null)
  const seqRef = useRef(0)

  const load = useCallback(async () => {
    if (!jobId) return
    const seq = ++seqRef.current
    setLoading(true); setError(''); setNotFound(false); setCorrelationId(null)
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
    void load()
    return () => { seqRef.current++ }
  }, [load])

  return <div className="grid gap-6">
    <div className="flex flex-wrap items-center justify-between gap-3">
      <h1>Job details</h1>
      <Link className="text-violet-dark underline" to="/">Back to job directory</Link>
    </div>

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
