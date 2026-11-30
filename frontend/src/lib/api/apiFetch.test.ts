import { expect, it, vi } from 'vitest'
import { apiFetch, type HealthResponse } from './index'

it('requests same-origin health with credentials and forwards optional headers', async () => {
  const fetcher = vi.fn<typeof fetch>().mockResolvedValue(Response.json({ status: 'UP' }))
  vi.stubGlobal('fetch', fetcher)
  await expect(apiFetch<HealthResponse>('/health', {
    ifMatch: '"r1"', idempotencyKey: 'intent-1', profileId: 'profile-1', bearerToken: 'fixture',
  })).resolves.toEqual({ status: 'UP' })
  const [url, init] = fetcher.mock.calls[0]!
  expect(url).toBe('/api/v1/health')
  expect(init?.credentials).toBe('include')
  const headers = new Headers(init?.headers)
  expect(Object.fromEntries(headers)).toMatchObject({
    authorization: 'Bearer fixture', 'if-match': '"r1"', 'idempotency-key': 'intent-1', 'x-profile-id': 'profile-1',
  })
})
it('preserves a degraded but successful retrieval', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(Response.json({ retrievalMode: 'KEYWORD_FALLBACK' })))
  await expect(apiFetch('/jobs')).resolves.toEqual({ retrievalMode: 'KEYWORD_FALLBACK' })
})
it('captures structured transient errors and response headers', async () => {
  const detail = { status: 503, errorCode: 'TEMPORARILY_UNAVAILABLE', retryable: true,
    message: 'Try again', correlationId: 'request-1', timestamp: '2026-11-30T12:00:00Z', path: '/ready' }
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(Response.json(detail, {
    status: 503, headers: { 'Retry-After': '5', 'X-Correlation-Id': 'request-1' },
  })))
  await expect(apiFetch('/ready')).rejects.toMatchObject({ detail, status: 503, correlationId: 'request-1', retryAfter: 5 })
})
it('normalizes a disconnected network and a non-JSON gateway failure', async () => {
  vi.stubGlobal('fetch', vi.fn().mockRejectedValueOnce(new TypeError('internal diagnostics'))
    .mockResolvedValueOnce(new Response('gateway diagnostics', { status: 502 })))
  await expect(apiFetch('/health')).rejects.toMatchObject({ status: 0, message: 'Cannot reach the service.' })
  await expect(apiFetch('/health')).rejects.toMatchObject({ status: 502, message: 'Request failed.' })
})
