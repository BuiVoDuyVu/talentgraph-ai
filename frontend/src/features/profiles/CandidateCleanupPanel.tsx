import { useCallback, useEffect, useRef, useState } from 'react'
import { AlertBanner } from '../../components/ui/AlertBanner'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { StatusBadge } from '../../components/ui/StatusBadge'
import { ApiFailure, type CleanupReceipt, type Page } from '../../lib/api'
import { useAuth } from '../auth/AuthProvider'

interface CandidateCleanupPanelProps {
  profileId: string | null
  refreshToken: number
  onCorrelationId?: (cid: string | null) => void
  onProfileDeleted?: (receipt: CleanupReceipt) => void
}

export function CandidateCleanupPanel({
  profileId,
  refreshToken,
  onCorrelationId,
  onProfileDeleted,
}: CandidateCleanupPanelProps) {
  const { authedFetchWithMeta } = useAuth()
  const [receipts, setReceipts] = useState<CleanupReceipt[]>([])
  const [loading, setLoading] = useState(true)
  const [nextCursor, setNextCursor] = useState<string | null>(null)
  const [hasPrior, setHasPrior] = useState(false)
  const [confirmingDelete, setConfirmingDelete] = useState(false)
  const [deletingProfile, setDeletingProfile] = useState(false)
  const [inspectingId, setInspectingId] = useState<string | null>(null)
  const [selectedReceipt, setSelectedReceipt] = useState<CleanupReceipt | null>(null)
  const [notice, setNotice] = useState('')
  const [error, setError] = useState('')

  const listSeqRef = useRef(0)
  const detailSeqRef = useRef(0)
  const detailPanelRef = useRef<HTMLElement | null>(null)
  const lastTriggerRef = useRef<HTMLButtonElement | null>(null)
  const refreshBtnRef = useRef<HTMLButtonElement | null>(null)
  const deleteProfileBtnRef = useRef<HTMLButtonElement | null>(null)
  const confirmDeleteBtnRef = useRef<HTMLButtonElement | null>(null)
  const pendingFocusRestoreRef = useRef(false)
  const restoreDeleteTriggerRef = useRef(false)
  const onCidRef = useRef(onCorrelationId)
  onCidRef.current = onCorrelationId
  const onDeletedRef = useRef(onProfileDeleted)
  onDeletedRef.current = onProfileDeleted

  const resetDetail = useCallback((restoreFocus = false) => {
    detailSeqRef.current++
    pendingFocusRestoreRef.current = restoreFocus
    setInspectingId(null)
    setSelectedReceipt(null)
  }, [])

  useEffect(() => {
    if (selectedReceipt) {
      pendingFocusRestoreRef.current = false
      detailPanelRef.current?.focus()
    } else if (pendingFocusRestoreRef.current && inspectingId === null) {
      pendingFocusRestoreRef.current = false
      if (lastTriggerRef.current?.isConnected) {
        lastTriggerRef.current.focus()
      } else {
        refreshBtnRef.current?.focus()
      }
    }
  }, [selectedReceipt, inspectingId])

  useEffect(() => {
    if (confirmingDelete) {
      confirmDeleteBtnRef.current?.focus()
    } else if (restoreDeleteTriggerRef.current) {
      restoreDeleteTriggerRef.current = false
      deleteProfileBtnRef.current?.focus()
    }
  }, [confirmingDelete])

  const loadCleanups = useCallback(async (cursor?: string, resetSelection = false) => {
    const seq = ++listSeqRef.current
    if (resetSelection) {
      resetDetail(false)
    }
    setLoading(true)
    setError('')
    try {
      const qs = new URLSearchParams({ limit: '20' })
      if (cursor) qs.set('cursor', cursor)
      const { data, correlationId } = await authedFetchWithMeta<Page<CleanupReceipt>>(
        `cleanups?${qs.toString()}`,
        { method: 'GET' },
      )
      if (seq !== listSeqRef.current) return
      if (correlationId) onCidRef.current?.(correlationId)
      setReceipts(Array.isArray(data?.items) ? data.items : [])
      setNextCursor(data?.page?.nextCursor ?? null)
      setHasPrior(Boolean(cursor))
    } catch (failure) {
      if (seq !== listSeqRef.current) return
      const res = failure instanceof ApiFailure ? failure : null
      if (res?.correlationId) onCidRef.current?.(res.correlationId)
      setError('Could not load cleanup receipts. Try again.')
    } finally {
      if (seq === listSeqRef.current) setLoading(false)
    }
  }, [authedFetchWithMeta, resetDetail])

  useEffect(() => {
    void loadCleanups()
  }, [loadCleanups, refreshToken])

  async function inspectReceipt(cleanupId: string, trigger: HTMLButtonElement | null) {
    lastTriggerRef.current = trigger
    const seq = ++detailSeqRef.current
    setInspectingId(cleanupId)
    setError('')
    try {
      const { data, correlationId } = await authedFetchWithMeta<CleanupReceipt>(
        `cleanups/${encodeURIComponent(cleanupId)}`,
        { method: 'GET' },
      )
      if (seq !== detailSeqRef.current) return
      if (correlationId) onCidRef.current?.(correlationId)
      setSelectedReceipt(data)
    } catch (failure) {
      if (seq !== detailSeqRef.current) return
      const res = failure instanceof ApiFailure ? failure : null
      if (res?.correlationId) onCidRef.current?.(res.correlationId)
      setError(res?.status === 404
        ? 'Cleanup receipt not found or expired.'
        : 'Could not load cleanup receipt details.')
    } finally {
      if (seq === detailSeqRef.current) setInspectingId(null)
    }
  }

  async function handleDeleteProfile() {
    if (!profileId) return
    resetDetail(false)
    lastTriggerRef.current = refreshBtnRef.current
    setDeletingProfile(true)
    setError('')
    setNotice('')
    try {
      const { data: receipt, correlationId } = await authedFetchWithMeta<CleanupReceipt>('profile', {
        method: 'DELETE',
        profileId,
      })
      if (correlationId) onCidRef.current?.(correlationId)
      setConfirmingDelete(false)
      setSelectedReceipt(receipt)
      setNotice(`Profile deletion submitted (receipt ${receipt.state}). Access is revoked immediately while physical cleanup completes.`)
      onDeletedRef.current?.(receipt)
      await loadCleanups()
    } catch (failure) {
      const res = failure instanceof ApiFailure ? failure : null
      if (res?.correlationId) onCidRef.current?.(res.correlationId)
      setError(res?.status === 404
        ? 'Profile is no longer active.'
        : 'Could not submit profile deletion. Try again.')
    } finally {
      setDeletingProfile(false)
    }
  }

  const navDisabled = loading || deletingProfile || inspectingId !== null

  return (
    <Card id="cand-cleanups" aria-busy={loading || deletingProfile}>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h2>Deletion &amp; cleanup receipts (C7)</h2>
          <p className="mt-1 text-sm text-text-secondary">
            Track active-data revocation and physical cleanup progress. Submission revokes visibility immediately; completed status confirms source, derived, and projection purge.
          </p>
        </div>
        <Button ref={refreshBtnRef} variant="secondary" disabled={navDisabled} onClick={() => void loadCleanups(undefined, true)}>
          Refresh receipts
        </Button>
      </div>

      {notice && <div className="mt-3"><AlertBanner tone="success">{notice}</AlertBanner></div>}
      {error && <div className="mt-3"><AlertBanner tone="error">{error}</AlertBanner></div>}

      {profileId && (
        <div className="mt-4 rounded-r-md border border-border bg-surface-subtle p-4">
          <h3 className="text-base font-semibold">Delete synthetic profile</h3>
          <p className="mt-1 text-sm text-text-secondary">
            Deleting your profile immediately freezes existing applications (D1), revokes all uploaded resumes, and removes all profile assertions.
          </p>
          {!confirmingDelete ? (
            <div className="mt-3">
              <Button ref={deleteProfileBtnRef} variant="destructive" disabled={deletingProfile} onClick={() => setConfirmingDelete(true)}>
                Delete profile
              </Button>
            </div>
          ) : (
            <div className="mt-3 flex flex-wrap items-center gap-2">
              <Button ref={confirmDeleteBtnRef} variant="destructive" loading={deletingProfile} onClick={() => void handleDeleteProfile()}>
                Confirm delete profile
              </Button>
              <Button
                variant="secondary"
                disabled={deletingProfile}
                onClick={() => {
                  restoreDeleteTriggerRef.current = true
                  setConfirmingDelete(false)
                }}
              >
                Cancel
              </Button>
            </div>
          )}
        </div>
      )}

      {selectedReceipt && (
        <section
          ref={detailPanelRef}
          tabIndex={-1}
          aria-labelledby="cand-cleanup-detail-heading"
          className="mt-4 grid min-w-0 gap-2 rounded-r-md border border-violet-dark bg-surface-subtle p-4"
        >
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="min-w-0">
              <h3 id="cand-cleanup-detail-heading" className="font-semibold">Cleanup receipt detail</h3>
              <p className="break-all font-mono text-xs text-text-secondary">
                {selectedReceipt.targetScope} · Target: {selectedReceipt.targetId}
              </p>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <StatusBadge status={selectedReceipt.state} />
              <Button variant="secondary" onClick={() => resetDetail(true)}>Close receipt</Button>
            </div>
          </div>
          <p className="min-w-0 break-all text-xs text-text-secondary">
            Receipt ID: <span className="font-mono">{selectedReceipt.cleanupId}</span> · Requested {selectedReceipt.requestedAt}
            {selectedReceipt.completedAt ? ` · Completed ${selectedReceipt.completedAt}` : ''}
          </p>
          <ul className="mt-1 flex flex-wrap gap-2">
            {(Array.isArray(selectedReceipt.steps) ? selectedReceipt.steps : []).map(step => (
              <li key={step.name} className="flex items-center gap-1.5 rounded-r-sm border border-border bg-surface px-2.5 py-1 text-xs">
                <span className="font-medium">{step.name}</span>
                <StatusBadge status={step.status} />
              </li>
            ))}
          </ul>
        </section>
      )}

      <div className="mt-5">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="text-base font-semibold">Cleanup history</h3>
          <div className="flex flex-wrap items-center gap-2">
            {hasPrior && (
              <Button variant="secondary" disabled={navDisabled} onClick={() => void loadCleanups(undefined, true)}>
                First page
              </Button>
            )}
            {nextCursor && (
              <Button variant="secondary" disabled={navDisabled} onClick={() => void loadCleanups(nextCursor, true)}>
                Next page
              </Button>
            )}
          </div>
        </div>

        {loading ? (
          <p role="status" className="mt-3 text-sm text-text-secondary">Loading cleanup receipts…</p>
        ) : receipts.length === 0 ? (
          <p className="mt-3 text-sm text-text-secondary">No deletion or cleanup receipts recorded.</p>
        ) : (
          <ul className="mt-3 grid gap-3">
            {receipts.map(receipt => (
              <li key={receipt.cleanupId} className="flex flex-wrap items-center justify-between gap-3 rounded-r-sm border border-border p-3">
                <div className="min-w-0 grid gap-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="font-medium">{receipt.targetScope} cleanup</span>
                    <StatusBadge status={receipt.state} />
                  </div>
                  <p className="break-all font-mono text-xs text-text-secondary">
                    Target: {receipt.targetId} · Requested {receipt.requestedAt}
                  </p>
                </div>
                <Button
                  variant="secondary"
                  loading={inspectingId === receipt.cleanupId}
                  disabled={inspectingId !== null || deletingProfile}
                  aria-label={`Inspect cleanup receipt ${receipt.cleanupId}`}
                  onClick={e => void inspectReceipt(receipt.cleanupId, e.currentTarget)}
                >
                  Inspect receipt
                </Button>
              </li>
            ))}
          </ul>
        )}
      </div>
    </Card>
  )
}
