import { useCallback, useEffect, useRef, useState } from 'react'
import { AlertBanner } from '../../components/ui/AlertBanner'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { StatusBadge } from '../../components/ui/StatusBadge'
import {
  ApiFailure,
  type Page,
  type ScreeningDecision,
  type ScreeningReviewItem,
  type ScreeningStatus,
  type ScreeningSummary,
} from '../../lib/api'
import { useAuth } from '../auth/AuthProvider'

const REVIEW_STATUS_FILTERS: { value: '' | ScreeningStatus; label: string }[] = [
  { value: '', label: 'All pending review statuses' },
  { value: 'NEEDS_REVIEW', label: 'NEEDS_REVIEW' },
  { value: 'SUSPECTED_SPAM', label: 'SUSPECTED_SPAM' },
  { value: 'QUARANTINED', label: 'QUARANTINED' },
  { value: 'INVALID_FILE', label: 'INVALID_FILE' },
  { value: 'PROCESSING_FAILED', label: 'PROCESSING_FAILED' },
]

const ORDERED_STATUSES: ScreeningStatus[] = [
  'PENDING_SCREENING',
  'VALID',
  'INVALID_FILE',
  'QUARANTINED',
  'DUPLICATE',
  'SUSPECTED_SPAM',
  'NEEDS_REVIEW',
  'PROCESSING_FAILED',
]

const APPROVE_REASONS = ['HUMAN_VERIFIED_VALID', 'CONTENT_REVIEW_CLEARED'] as const
const NON_ELIGIBLE_REASONS = [
  'CONFIRMED_NON_RESUME',
  'CONFIRMED_SPAM',
  'CONFIRMED_UNSAFE',
  'CONFIRMED_INVALID_FILE',
  'POLICY_VIOLATION',
  'SYNTHETIC_CHECK_FAILED',
] as const

interface AdminScreeningPanelProps {
  onCorrelationId?: (cid: string | null) => void
  onDecisionCommitted?: () => void
}

export function AdminScreeningPanel({
  onCorrelationId,
  onDecisionCommitted,
}: AdminScreeningPanelProps) {
  const { authedFetchWithMeta } = useAuth()
  const [summary, setSummary] = useState<ScreeningSummary | null>(null)
  const [summaryLoading, setSummaryLoading] = useState(true)
  const [summaryError, setSummaryError] = useState('')

  const [queue, setQueue] = useState<ScreeningReviewItem[]>([])
  const [queueCursor, setQueueCursor] = useState<string | null>(null)
  const [queueHasPrior, setQueueHasPrior] = useState(false)
  const [statusFilter, setStatusFilter] = useState<'' | ScreeningStatus>('')
  const [queueLoading, setQueueLoading] = useState(true)
  const [queueError, setQueueError] = useState('')

  const [approveReason, setApproveReason] = useState<(typeof APPROVE_REASONS)[number]>('HUMAN_VERIFIED_VALID')
  const [rejectReason, setRejectReason] = useState<(typeof NON_ELIGIBLE_REASONS)[number]>('CONFIRMED_NON_RESUME')
  const [busyAction, setBusyAction] = useState<{ resumeId: string; decision: ScreeningDecision } | null>(null)
  const [conflictNeedsReload, setConflictNeedsReload] = useState(false)
  const [notice, setNotice] = useState('')
  const [error, setError] = useState('')

  const summarySeqRef = useRef(0)
  const queueSeqRef = useRef(0)
  const onCidRef = useRef(onCorrelationId)
  onCidRef.current = onCorrelationId
  const onDecidedRef = useRef(onDecisionCommitted)
  onDecidedRef.current = onDecisionCommitted

  const loadSummary = useCallback(async () => {
    const seq = ++summarySeqRef.current
    setSummaryLoading(true)
    setSummaryError('')
    try {
      const { data, correlationId } = await authedFetchWithMeta<ScreeningSummary>('admin/screening/summary')
      if (seq !== summarySeqRef.current) return
      if (correlationId) onCidRef.current?.(correlationId)
      setSummary(data)
    } catch (failure) {
      if (seq !== summarySeqRef.current) return
      const res = failure instanceof ApiFailure ? failure : null
      if (res?.correlationId) onCidRef.current?.(res.correlationId)
      setSummaryError('Could not load Stage 1 screening telemetry.')
    } finally {
      if (seq === summarySeqRef.current) setSummaryLoading(false)
    }
  }, [authedFetchWithMeta])

  const loadQueue = useCallback(async (filter: '' | ScreeningStatus, cursor?: string) => {
    const seq = ++queueSeqRef.current
    setQueueLoading(true)
    setQueueError('')
    try {
      const qs = new URLSearchParams({ limit: '20' })
      if (filter) qs.set('status', filter)
      if (cursor) qs.set('cursor', cursor)
      const { data, correlationId } = await authedFetchWithMeta<Page<ScreeningReviewItem>>(
        `admin/screening/review-queue?${qs.toString()}`,
      )
      if (seq !== queueSeqRef.current) return
      if (correlationId) onCidRef.current?.(correlationId)
      setQueue(Array.isArray(data?.items) ? data.items : [])
      setQueueCursor(data?.page?.nextCursor ?? null)
      setQueueHasPrior(Boolean(cursor))
    } catch (failure) {
      if (seq !== queueSeqRef.current) return
      const res = failure instanceof ApiFailure ? failure : null
      if (res?.correlationId) onCidRef.current?.(res.correlationId)
      setQueueError('Could not load human review queue.')
    } finally {
      if (seq === queueSeqRef.current) setQueueLoading(false)
    }
  }, [authedFetchWithMeta])

  useEffect(() => {
    void loadSummary()
    void loadQueue('')
    return () => {
      summarySeqRef.current++
      queueSeqRef.current++
    }
  }, [loadSummary, loadQueue])

  async function applyDecision(item: ScreeningReviewItem, decision: ScreeningDecision) {
    setBusyAction({ resumeId: item.resumeId, decision })
    setConflictNeedsReload(false)
    setNotice('')
    setError('')
    const reasonCode = decision === 'APPROVE_FOR_STAGE2' ? approveReason : rejectReason
    try {
      const { data, correlationId } = await authedFetchWithMeta<ScreeningReviewItem>(
        `admin/screening/${encodeURIComponent(item.resumeId)}/decision`,
        {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            expectedProcessingJobId: item.processingJobId,
            decision,
            reasonCode,
          }),
        },
      )
      if (correlationId) onCidRef.current?.(correlationId)
      setNotice(
        decision === 'APPROVE_FOR_STAGE2'
          ? `Approved resume for Stage 2 (${data.screeningStatus}) and audited without modifying application stages.`
          : `Confirmed document non-eligible (${data.screeningStatus}) and audited; candidate prompted to resubmit.`,
      )
      await Promise.all([loadSummary(), loadQueue(statusFilter)])
      onDecidedRef.current?.()
    } catch (failure) {
      const res = failure instanceof ApiFailure ? failure : null
      if (res?.correlationId) onCidRef.current?.(res.correlationId)
      if (res?.status === 409 && res.detail?.errorCode === 'REVISION_CONFLICT') {
        setConflictNeedsReload(true)
        setError('Processing job version changed concurrently. Reload the review queue before deciding.')
      } else if (res?.status === 409 && res.detail?.errorCode === 'INVALID_STATE') {
        setError('Action blocked: quarantined or unparsed files cannot be approved for Stage 2, or this item was already decided.')
      } else {
        setError('Could not record screening review decision. Try again.')
      }
    } finally {
      setBusyAction(null)
    }
  }

  return (
    <Card id="admin-screening" aria-busy={summaryLoading || queueLoading || busyAction !== null}>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2>Stage 1 CV screening &amp; human review queue (A2)</h2>
          <p className="mt-1 text-sm text-text-secondary">
            Redacted Stage 1 telemetry and human oversight only. Zero raw CV downloads; decisions never auto-reject candidate applications.
          </p>
        </div>
        <Button
          variant="secondary"
          disabled={summaryLoading || queueLoading || busyAction !== null}
          onClick={() => {
            setConflictNeedsReload(false)
            setError('')
            void loadSummary()
            void loadQueue(statusFilter)
          }}
        >
          Reload screening
        </Button>
      </div>

      {notice && <div className="mt-3"><AlertBanner tone="success">{notice}</AlertBanner></div>}
      {error && (
        <div className="mt-3">
          <AlertBanner tone="error">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span>{error}</span>
              {conflictNeedsReload && (
                <Button
                  variant="secondary"
                  disabled={summaryLoading || queueLoading || busyAction !== null}
                  onClick={() => {
                    setConflictNeedsReload(false)
                    setError('')
                    void loadSummary()
                    void loadQueue(statusFilter)
                  }}
                >
                  Reload review queue
                </Button>
              )}
            </div>
          </AlertBanner>
        </div>
      )}

      {summaryLoading ? (
        <p role="status" className="mt-4 text-sm text-text-secondary">Loading Stage 1 screening telemetry…</p>
      ) : summaryError ? (
        <div className="mt-4 grid gap-2">
          <AlertBanner tone="error">{summaryError}</AlertBanner>
          <div><Button variant="secondary" onClick={() => void loadSummary()}>Retry telemetry</Button></div>
        </div>
      ) : summary && (
        <div className="mt-4 grid gap-3">
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            <div className="rounded-r-sm border border-border bg-surface-subtle p-3">
              <p className="text-xs text-text-secondary">Pending human review</p>
              <p className="mt-1 font-mono text-xl font-semibold text-text-primary">{summary.pendingHumanReviewCount}</p>
            </div>
            <div className="rounded-r-sm border border-border bg-surface-subtle p-3">
              <p className="text-xs text-text-secondary">Stage 2 eligible (VALID)</p>
              <p className="mt-1 font-mono text-xl font-semibold text-emerald-text">{summary.stage2EligibleCount}</p>
            </div>
            <div className="rounded-r-sm border border-border bg-surface-subtle p-3">
              <p className="text-xs text-text-secondary">Stage 1 blocked or reused</p>
              <p className="mt-1 font-mono text-xl font-semibold text-violet-dark">{summary.stage1BlockedOrReusedCount}</p>
            </div>
            <div className="rounded-r-sm border border-border bg-surface-subtle p-3">
              <p className="text-xs text-text-secondary">Median local parse duration</p>
              <p className="mt-1 font-mono text-xl font-semibold text-text-primary">
                {summary.medianProcessingDurationMs !== null ? `${summary.medianProcessingDurationMs} ms` : '—'}
              </p>
            </div>
          </div>
          <ul aria-label="Stage 1 counts by screening status" className="flex flex-wrap gap-2 rounded-r-sm border border-border bg-surface-subtle p-3">
            {ORDERED_STATUSES.map(st => (
              <li key={st} className="inline-flex items-center gap-1.5 rounded-r-sm border border-border bg-surface px-2.5 py-1 text-xs">
                <StatusBadge status={st} />
                <span className="font-mono font-semibold text-text-primary">{summary.countsByStatus?.[st] ?? 0}</span>
              </li>
            ))}
          </ul>
        </div>
      )}

      <div className="mt-5 flex flex-wrap items-end justify-between gap-3 border-t border-border pt-4">
        <div className="flex flex-wrap items-end gap-3">
          <div className="grid gap-1">
            <label htmlFor="screening-status-filter" className="text-xs font-medium">Queue status filter</label>
            <select
              id="screening-status-filter"
              className="min-h-11 rounded-r-sm border border-border-strong bg-surface px-3 py-2 text-sm"
              value={statusFilter}
              disabled={queueLoading || busyAction !== null}
              onChange={e => {
                const next = e.target.value as '' | ScreeningStatus
                setStatusFilter(next)
                void loadQueue(next)
              }}
            >
              {REVIEW_STATUS_FILTERS.map(opt => (
                <option key={opt.value || 'ALL'} value={opt.value}>{opt.label}</option>
              ))}
            </select>
          </div>
          <div className="grid gap-1">
            <label htmlFor="screening-approve-reason" className="text-xs font-medium">Approve reason code</label>
            <select
              id="screening-approve-reason"
              className="min-h-11 rounded-r-sm border border-border-strong bg-surface px-3 py-2 text-sm"
              value={approveReason}
              disabled={busyAction !== null}
              onChange={e => setApproveReason(e.target.value as (typeof APPROVE_REASONS)[number])}
            >
              {APPROVE_REASONS.map(code => <option key={code} value={code}>{code}</option>)}
            </select>
          </div>
          <div className="grid gap-1">
            <label htmlFor="screening-reject-reason" className="text-xs font-medium">Non-eligible reason code</label>
            <select
              id="screening-reject-reason"
              className="min-h-11 rounded-r-sm border border-border-strong bg-surface px-3 py-2 text-sm"
              value={rejectReason}
              disabled={busyAction !== null}
              onChange={e => setRejectReason(e.target.value as (typeof NON_ELIGIBLE_REASONS)[number])}
            >
              {NON_ELIGIBLE_REASONS.map(code => <option key={code} value={code}>{code}</option>)}
            </select>
          </div>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          {queueHasPrior && (
            <Button variant="secondary" disabled={queueLoading || busyAction !== null} onClick={() => void loadQueue(statusFilter)}>
              First review page
            </Button>
          )}
          {queueCursor && (
            <Button variant="secondary" disabled={queueLoading || busyAction !== null} onClick={() => void loadQueue(statusFilter, queueCursor)}>
              Next review page
            </Button>
          )}
        </div>
      </div>

      {queueLoading ? (
        <p role="status" className="mt-4 text-sm text-text-secondary">Loading human review queue…</p>
      ) : queueError ? (
        <div className="mt-4 grid gap-2">
          <AlertBanner tone="error">{queueError}</AlertBanner>
          <div><Button variant="secondary" onClick={() => void loadQueue(statusFilter)}>Retry review queue</Button></div>
        </div>
      ) : queue.length === 0 ? (
        <p className="mt-4 text-sm text-text-secondary">No documents currently awaiting human Stage 1 review.</p>
      ) : (
        <ul className="mt-4 grid gap-3">
          {queue.map(item => {
            const canApprove = item.screeningStatus === 'NEEDS_REVIEW' || item.screeningStatus === 'SUSPECTED_SPAM'
            const approvingThis = busyAction?.resumeId === item.resumeId && busyAction.decision === 'APPROVE_FOR_STAGE2'
            const rejectingThis = busyAction?.resumeId === item.resumeId && busyAction.decision === 'CONFIRM_NON_ELIGIBLE'
            return (
              <li key={item.processingJobId} className="grid gap-2 rounded-r-sm border border-border p-3 text-sm">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="min-w-0">
                    <p className="font-mono text-xs text-text-secondary">
                      Resume: {item.resumeId.slice(0, 8)}… · Profile ref: {item.profileRef}
                    </p>
                    <p className="mt-1 text-text-primary">{item.evidenceSummary}</p>
                  </div>
                  <StatusBadge status={item.screeningStatus} />
                </div>
                <div className="flex flex-wrap items-center gap-2 text-xs text-text-secondary">
                  {item.qualityScore !== null && (
                    <span>Readability (non-hiring): <strong className="font-mono">{item.qualityScore}/100</strong></span>
                  )}
                  <span>Confidence: <strong>{item.confidenceLevel}</strong></span>
                  {item.reasonCodes.map(code => (
                    <span key={code} className="rounded-r-sm border border-border bg-surface-subtle px-2 py-0.5 font-mono">
                      {code}
                    </span>
                  ))}
                </div>
                <div className="flex flex-wrap items-center gap-2 pt-1">
                  {canApprove ? (
                    <Button
                      variant="primary"
                      loading={approvingThis}
                      disabled={busyAction !== null}
                      aria-label={`Approve resume ${item.resumeId.slice(0, 8)} for Stage 2`}
                      onClick={() => void applyDecision(item, 'APPROVE_FOR_STAGE2')}
                    >
                      Approve for Stage 2
                    </Button>
                  ) : (
                    <span className="text-xs text-text-secondary">
                      Blocked from Stage 2 approval (unsafe or unparsed file; candidate resubmission required).
                    </span>
                  )}
                  <Button
                    variant="secondary"
                    loading={rejectingThis}
                    disabled={busyAction !== null}
                    aria-label={`Confirm resume ${item.resumeId.slice(0, 8)} non-eligible`}
                    onClick={() => void applyDecision(item, 'CONFIRM_NON_ELIGIBLE')}
                  >
                    Confirm non-eligible
                  </Button>
                </div>
              </li>
            )
          })}
        </ul>
      )}
    </Card>
  )
}
