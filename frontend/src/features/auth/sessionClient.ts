import { ApiFailure, type ApiErrorResponse } from '../../lib/api'
import { createSessionCoordinator, type Command, type Grant, type SessionEvent } from './session'

type Reply = { event?: 'session'; id: number; grant: Grant | null; error?: {
  status: number; correlationId: string | null; retryAfter: number | null; detail?: ApiErrorResponse
} }
type Pending = { resolve: (grant: Grant | null) => void; reject: (error: ApiFailure) => void }

export function connectSession(publish: SessionEvent): { execute: (command: Command) => Promise<Grant | null>; close: () => void } {
  if (typeof SharedWorker === 'undefined') {
    const channel = typeof BroadcastChannel === 'undefined' ? null : new BroadcastChannel('tg-identity')
    const local = createSessionCoordinator(grant => { publish(grant); channel?.postMessage(grant) })
    if (channel) channel.onmessage = ({ data }: MessageEvent<Grant | null>) => { local.adopt(data); publish(data) }
    return {
      execute: (command: Command) => navigator.locks
        ? navigator.locks.request('tg-identity', () => local(command)) : local(command),
      close: () => channel?.close(),
    }
  }

  const worker = new SharedWorker(new URL('./session.worker.ts', import.meta.url), { type: 'module', name: 'tg-identity' })
  const pending = new Map<number, Pending>()
  let sequence = 0
  let closed = false
  function stop() {
    closed = true
    for (const request of pending.values()) request.reject(new ApiFailure('Session connection closed.', 0))
    pending.clear()
    worker.port.close()
  }
  worker.port.onmessage = ({ data }: MessageEvent<Reply>) => {
    if (data.event === 'session') { publish(data.grant); return }
    const request = pending.get(data.id)
    if (!request) return
    pending.delete(data.id)
    const e = data.error
    if (e) request.reject(new ApiFailure('Account access failed.', e.status, e.correlationId, e.retryAfter, e.detail))
    else request.resolve(data.grant)
  }
  worker.onerror = stop
  worker.port.onmessageerror = stop
  worker.port.start()
  return {
    execute: (command: Command) => new Promise<Grant | null>((resolve, reject) => {
      if (closed) { reject(new ApiFailure('Session connection closed.', 0)); return }
      const id = ++sequence
      pending.set(id, { resolve, reject })
      worker.port.postMessage({ id, command })
    }),
    close: () => { worker.port.postMessage({ command: { kind: 'disconnect' } }); stop() },
  }
}
