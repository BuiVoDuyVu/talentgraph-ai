import { SkeletonCard } from './Card'
import type { DashboardCounts } from '../../lib/api'

export function isValidDashboardCounts(value: unknown): value is DashboardCounts {
  if (!value || typeof value !== 'object') return false
  const c = value as Record<string, unknown>
  return (
    typeof c.submitted === 'number' && Number.isFinite(c.submitted) &&
    typeof c.inReview === 'number' && Number.isFinite(c.inReview) &&
    typeof c.offered === 'number' && Number.isFinite(c.offered) &&
    typeof c.rejected === 'number' && Number.isFinite(c.rejected)
  )
}

export function DashboardKpiGrid({
  counts,
  loading,
  emptyText,
}: {
  counts: DashboardCounts | null
  loading: boolean
  emptyText: string
}) {
  if (loading) {
    return (
      <div role="status" aria-busy="true" aria-label="Loading dashboard counts" className="mt-4 grid grid-cols-2 gap-3 sm:grid-cols-4">
        <div aria-hidden="true"><SkeletonCard /></div>
        <div aria-hidden="true"><SkeletonCard /></div>
        <div aria-hidden="true"><SkeletonCard /></div>
        <div aria-hidden="true"><SkeletonCard /></div>
      </div>
    )
  }
  if (!isValidDashboardCounts(counts)) {
    return <p className="mt-3 text-text-secondary">{emptyText}</p>
  }
  const total = counts.submitted + counts.inReview + counts.offered + counts.rejected
  return (
    <div className="mt-4 grid gap-3">
      <dl className="grid grid-cols-2 gap-3 sm:grid-cols-4">
        <div className="rounded-r-md border border-border bg-surface-subtle p-4">
          <dt className="text-sm font-medium text-text-secondary">Submitted</dt>
          <dd className="mt-1 font-display text-[32px] font-bold leading-10 text-text-primary md:text-4xl">{counts.submitted}</dd>
        </div>
        <div className="rounded-r-md border border-lavender-border bg-lavender p-4">
          <dt className="text-sm font-medium text-violet-dark">In review</dt>
          <dd className="mt-1 font-display text-[32px] font-bold leading-10 text-violet-dark md:text-4xl">{counts.inReview}</dd>
        </div>
        <div className="rounded-r-md border border-emerald-border bg-emerald-soft p-4">
          <dt className="text-sm font-medium text-emerald-text">Offered</dt>
          <dd className="mt-1 font-display text-[32px] font-bold leading-10 text-emerald-text md:text-4xl">{counts.offered}</dd>
        </div>
        <div className="rounded-r-md border border-error-border bg-error-soft p-4">
          <dt className="text-sm font-medium text-error-text">Rejected</dt>
          <dd className="mt-1 font-display text-[32px] font-bold leading-10 text-error-text md:text-4xl">{counts.rejected}</dd>
        </div>
      </dl>
      <p className="text-xs text-text-secondary">Total tracked applications: <strong className="font-mono">{total}</strong></p>
    </div>
  )
}
