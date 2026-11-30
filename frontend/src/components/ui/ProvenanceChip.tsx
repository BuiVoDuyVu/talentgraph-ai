import { FileCheck, PenLine } from 'lucide-react'

export function ProvenanceChip({ source }: { source: 'EXTRACTION_ACCEPTED' | 'OWNER_AUTHORED' }) {
  const extracted = source === 'EXTRACTION_ACCEPTED'
  const Icon = extracted ? FileCheck : PenLine
  return <span className="chip border border-border"><Icon size={15} aria-hidden="true" />
    {extracted ? 'Accepted extraction' : 'Owner authored'}
  </span>
}
