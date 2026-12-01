type Details = {
  correlationId?: string
  ETag?: string
  revision?: number
  auditId?: string
  operationKey?: string
  microUsd?: string
}
export function TechnicalDetailsDrawer({ microUsd, ...details }: Details) {
  return <details className="rounded-r-md bg-navy-deep p-4 text-surface">
    <summary className="cursor-pointer font-medium">Technical details</summary>
    <dl className="mt-3 grid gap-2 font-mono text-sm">
      {Object.entries({ ...details, 'micro-USD': microUsd }).filter(([, v]) => v !== undefined)
        .map(([k,v]) => <div key={k}><dt className="text-lavender">{k}</dt><dd className="break-all">{v}</dd></div>)}
    </dl>
  </details>
}
