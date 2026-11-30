import { useEffect, useState } from 'react'
import { Activity } from 'lucide-react'
import { apiFetch, ApiFailure, type HealthResponse } from '../lib/api'
import { Button } from '../components/ui/Button'

type State = 'Loading' | 'Healthy (UP)' | 'Unavailable' | 'Unavailable (503)'
export function HealthStatusWidget() {
  const [state, setState] = useState<State>('Loading')
  const [attempt, setAttempt] = useState(0)
  useEffect(() => {
    const controller = new AbortController()
    apiFetch<HealthResponse>('/health', { signal: controller.signal, cache: 'no-store' })
      .then(result => {
        if (!controller.signal.aborted) setState(result?.status === 'UP' ? 'Healthy (UP)' : 'Unavailable')
      }).catch((error: unknown) => {
        if (!controller.signal.aborted) setState(error instanceof ApiFailure && error.status === 503 ? 'Unavailable (503)' : 'Unavailable')
      })
    return () => controller.abort()
  }, [attempt])
  return <section aria-label="Backend health" className="flex flex-wrap items-center gap-3 border-t border-border pt-5">
    <Activity size={20} aria-hidden="true" /><span>Backend health</span>
    <span role="status" className="chip border border-border">{state}</span>
    {state.startsWith('Unavailable') && <Button variant="secondary" onClick={() => {
      setState('Loading')
      setAttempt(n => n + 1)
    }}>Retry</Button>}
  </section>
}
