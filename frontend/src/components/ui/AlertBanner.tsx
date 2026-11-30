import { CircleAlert, CircleCheck, Info, TriangleAlert } from 'lucide-react'
import type { ReactNode } from 'react'

const tones = {
  info: [Info, 'bg-lavender text-violet-dark'],
  success: [CircleCheck, 'bg-emerald-soft text-emerald-text'],
  warning: [TriangleAlert, 'bg-warning-soft text-warning-text'],
  error: [CircleAlert, 'bg-error-soft text-error-text'],
} as const

export function AlertBanner({ tone, children }: { tone: keyof typeof tones; children: ReactNode }) {
  const [Icon, color] = tones[tone]
  return <div role={tone === 'error' ? 'alert' : 'status'} aria-live={tone === 'error' ? undefined : 'polite'}
    className={'flex items-start gap-2 rounded-r-md p-4 ' + color}>
    <Icon size={20} aria-hidden="true" className="shrink-0" />{children}
  </div>
}
