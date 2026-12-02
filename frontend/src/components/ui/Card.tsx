import type { ComponentPropsWithoutRef } from 'react'

const frame = 'min-h-32 rounded-r-lg border border-border bg-surface p-6 shadow-card'
export function Card({ children, className, ...props }: ComponentPropsWithoutRef<'section'>) {
  return <section {...props} className={className ? `${frame} ${className}` : frame}>{children}</section>
}
export function SkeletonCard() {
  return <section className={frame} aria-busy="true" aria-label="Loading content">
    <div className="mb-3 h-5 w-1/3 rounded-r-sm bg-border" />
    <div className="h-4 w-2/3 rounded-r-sm bg-surface-subtle" />
  </section>
}
