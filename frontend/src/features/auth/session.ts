import { ApiFailure, apiFetch } from '../../lib/api'

export type Role = 'CANDIDATE' | 'RECRUITER' | 'ADMIN'
export type Actor = { accountId: string; role: Role }
export type Grant = { actor: Actor; accessToken: string; expiresAt: string }
export type Command = { kind: 'current' } | { kind: 'refresh' | 'logout'; token?: string }
  | { kind: 'login'; login: string; password: string }
export type SessionEvent = (grant: Grant | null) => void

export function credentials(login: string, password: string) {
  return { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ login, password }) }
}

// One instance in the origin's shared worker owns every rotation and cookie mutation.
export function createSessionCoordinator(publish: SessionEvent) {
  let grant: Grant | null = null
  let flight: Promise<Grant | null> | null = null
  let tail: Promise<void> = Promise.resolve()
  function update(next: Grant | null) { grant = next; publish(next); return next }
  function enqueue(action: () => Promise<Grant | null>) {
    const result = tail.then(action)
    tail = result.then(() => {}, () => {})
    return result
  }
  async function rotate() {
    try { return update(await apiFetch<Grant>('auth/sessions/refresh', { method: 'POST' })) }
    catch (error) {
      if (error instanceof ApiFailure && error.status === 401) update(null)
      throw error
    }
  }

  function execute(command: Command): Promise<Grant | null> {
    if (command.kind === 'current') return tail.then(() => grant)
    if (command.kind === 'refresh') {
      if (flight) return flight
      const result = enqueue(async () => {
        if (grant && command.token !== grant.accessToken && Date.parse(grant.expiresAt) > Date.now()+30_000) return grant
        return rotate()
      })
      flight = result
      const clear = () => { if (flight === result) flight = null }
      void result.then(clear, clear)
      return result
    }
    flight = null
    return enqueue(async () => {
      if (command.kind === 'login') return update(await apiFetch<Grant>('auth/sessions', credentials(command.login, command.password)))
      const token = grant?.accessToken ?? command.token
      if (token) {
        const revoke = (bearerToken: string) => apiFetch('auth/sessions/current', { method: 'DELETE', bearerToken })
        try { await revoke(token) }
        catch (error) {
          if (!(error instanceof ApiFailure && error.status === 401)) throw error
          // A suspended tab may still have a live refresh cookie after its access token expires.
          try { await revoke((await rotate())!.accessToken) }
          catch (retry) { if (!(retry instanceof ApiFailure && retry.status === 401)) throw retry }
        }
      }
      return update(null)
    })
  }
  return Object.assign(execute, { adopt(next: Grant | null) { grant = next } })
}
