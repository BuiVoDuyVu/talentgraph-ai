import { ApiFailure, type ApiErrorResponse } from '../../lib/api'
import { createSessionCoordinator, type Command, type Grant, type SessionEvent } from './session'

type Reply = { event?: 'session'; id: number; grant: Grant | null; error?: {
  status: number; correlationId: string | null; retryAfter: number | null; detail?: ApiErrorResponse
} }
type Pending = { resolve: (grant: Grant | null) => void; reject: (error: ApiFailure) => void }

type Snapshot = { revision: number; grant: Grant | null }
type PeerMessage =
  | { kind: 'update'; snapshot: Snapshot }
  | { kind: 'query'; request: string }
  | { kind: 'reply'; request: string; peer: string; snapshot: Snapshot }

// A lifetime lock makes live peers discoverable even before their first broadcast arrives.
function connectLocked(channel: BroadcastChannel, locks: LockManager, publish: SessionEvent) {
  const prefix = 'tg-identity-peer-'
  const peer = prefix + crypto.randomUUID()
  let snapshot: Snapshot = { revision: 0, grant: null }
  let release!: () => void
  const lifetime = new Promise<void>(resolve => { release = resolve })
  const ready = new Promise<void>((resolve, reject) => {
    void locks.request(peer, () => { resolve(); return lifetime }).catch(reject)
  })
  let closed = false
  let executing = false
  const disconnect = () => { release(); channel.close() }
  let onReply: ((message: Extract<PeerMessage, { kind: 'reply' }>) => void) | undefined
  const send = (message: PeerMessage) => channel.postMessage(message)
  const local = createSessionCoordinator(grant => {
    snapshot = { revision: snapshot.revision + 1, grant }
    send({ kind: 'update', snapshot })
    if (!closed) publish(grant)
  })
  function adopt(next: Snapshot) {
    if (next.revision <= snapshot.revision) return
    snapshot = next
    local.adopt(next.grant)
    if (!closed) publish(next.grant)
  }
  channel.onmessage = ({ data }: MessageEvent<PeerMessage>) => {
    if (data.kind === 'query') send({ kind: 'reply', request: data.request, peer, snapshot })
    else if (data.kind === 'reply') onReply?.(data)
    else adopt(data.snapshot)
  }
  async function synchronize() {
    const { held } = await locks.query()
    const peers = new Set(held?.map(lock => lock.name).filter(name => name?.startsWith(prefix) && name !== peer))
    if (!peers.size) return
    const request = crypto.randomUUID()
    await new Promise<void>((resolve, reject) => {
      // A suspended/closed peer must never turn an unknown state into permission to rotate.
      const timer = setTimeout(() => reject(new ApiFailure('Session synchronization timed out.', 0)), 1000)
      onReply = reply => {
        if (reply.request !== request || !peers.delete(reply.peer)) return
        adopt(reply.snapshot)
        if (!peers.size) { clearTimeout(timer); resolve() }
      }
      send({ kind: 'query', request })
    }).finally(() => { onReply = undefined })
  }
  return {
    execute: async (command: Command) => {
      await ready
      return locks.request('tg-identity', async () => {
        if (closed) throw new ApiFailure('Session connection closed.', 0)
        executing = true
        try {
          await synchronize()
          if (closed) throw new ApiFailure('Session connection closed.', 0)
          return await local(command)
        } finally {
          executing = false
          if (closed) disconnect()
        }
      })
    },
    close: () => { closed = true; if (!executing) disconnect() },
  }
}

export function connectSession(publish: SessionEvent): { execute: (command: Command) => Promise<Grant | null>; close: () => void } {
  if (typeof SharedWorker === 'undefined') {
    const channel = typeof BroadcastChannel === 'undefined' ? null : new BroadcastChannel('tg-identity')
    if (channel && navigator.locks) return connectLocked(channel, navigator.locks, publish)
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
