import { Check, CircleHelp, FileCheck, FileInput, FileSearch, ListFilter, X } from 'lucide-react'

const positive = 'bg-emerald-soft text-emerald-text'
const negative = 'bg-error-soft text-error-text'
const neutral = 'bg-surface-subtle text-text-primary'
const statuses = {
  CANDIDATE: [Check, 'Candidate', neutral],
  RECRUITER: [Check, 'Recruiter', neutral],
  ADMIN: [Check, 'Admin', neutral],
  SUPPORTED: [Check, 'Supported', positive],
  CONFIRMED_MISSING: [X, 'Confirmed missing', negative],
  UNKNOWN: [CircleHelp, 'Unknown', neutral],
  KEYWORD_FALLBACK: [ListFilter, 'Keyword fallback', 'bg-warning-soft text-warning-text'],
  SUBMITTED: [FileInput, 'Submitted', neutral],
  IN_REVIEW: [FileSearch, 'In review', 'bg-lavender text-violet-dark'],
  OFFERED: [FileCheck, 'Offered', positive],
  REJECTED: [X, 'Rejected', negative],
} as const

export function StatusBadge({ status }: { status: keyof typeof statuses }) {
  const [Icon, label, tone] = statuses[status]
  return <span className={'chip ' + tone}><Icon size={15} aria-hidden="true" />{label}</span>
}
