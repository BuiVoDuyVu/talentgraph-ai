import { ApiFailure } from '../../lib/api'
import { createSessionCoordinator, type Command } from './session'

const clients = new Set<MessagePort>()
const execute = createSessionCoordinator(grant => {
  for (const port of clients) port.postMessage({ event: 'session', grant })
})

self.addEventListener('connect', ((event: MessageEvent) => {
  const port = event.ports[0]!
  clients.add(port)
  port.onmessage = async ({ data }: MessageEvent<{ id: number; command: Command | { kind: 'disconnect' } }>) => {
    if (data.command.kind === 'disconnect') { clients.delete(port); port.close(); return }
    try { port.postMessage({ id: data.id, grant: await execute(data.command) }) }
    catch (failure) {
      const error = failure instanceof ApiFailure ? failure : new ApiFailure('Account access is unavailable.', 0)
      port.postMessage({ id: data.id, error: { status: error.status, correlationId: error.correlationId,
        retryAfter: error.retryAfter, detail: error.detail } })
    }
  }
  port.start()
}) as EventListener)
