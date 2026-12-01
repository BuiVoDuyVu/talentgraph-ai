import { errorCodes, type ApiErrorResponse } from './types'
export * from './types'

export interface ApiOptions extends RequestInit {
  idempotencyKey?: string
  ifMatch?: string
  profileId?: string
  bearerToken?: string
}

export interface ApiMeta<T> {
  data: T
  etag: string | null
  correlationId: string | null
}

export class ApiFailure extends Error {
  constructor(message: string, readonly status: number, readonly correlationId: string | null = null,
    readonly retryAfter: number | null = null, readonly detail?: ApiErrorResponse) {
    super(message)
  }
}

function isErrorBody(value: unknown): value is ApiErrorResponse {
  if (!value || typeof value !== 'object') return false
  const body = value as Record<string, unknown>
  return errorCodes.some(code => code === body.errorCode) && typeof body.status === 'number'
    && ['message','path','timestamp','correlationId'].every(key => typeof body[key] === 'string')
    && typeof body.retryable === 'boolean' && (body.fieldErrors === undefined ||
      (Array.isArray(body.fieldErrors) && body.fieldErrors.every(e =>
        e && typeof e.field === 'string' && typeof e.code === 'string')))
}

export async function apiFetchWithMeta<T>(route: string, options: ApiOptions = {}): Promise<ApiMeta<T>> {
  const base = new URL(import.meta.env.VITE_API_BASE_URL || '/api/v1', location.origin)
  const url = new URL(base.pathname.replace(/\/$/, '') + '/' + route.replace(/^\/+/, ''), location.origin)
  if (base.origin !== location.origin || url.origin !== location.origin ||
      !url.pathname.startsWith(base.pathname.replace(/\/$/, '') + '/')) {
    throw new ApiFailure('Invalid API destination.', 0)
  }
  const { idempotencyKey, ifMatch, profileId, bearerToken, ...init } = options
  const headers = new Headers(init.headers)
  headers.set('Accept', 'application/json')
  if (idempotencyKey) headers.set('Idempotency-Key', idempotencyKey)
  if (ifMatch) headers.set('If-Match', ifMatch)
  if (profileId) headers.set('X-Profile-Id', profileId)
  if (bearerToken) headers.set('Authorization', 'Bearer ' + bearerToken)
  let response: Response
  try {
    response = await fetch(url.pathname + url.search, { ...init, headers, credentials: 'include', redirect: 'error' })
  } catch {
    throw new ApiFailure('Cannot reach the service.', 0)
  }
  const correlationId = response.headers.get('X-Correlation-Id')
  const etag = response.headers.get('ETag')
  if (response.status === 204) return { data: undefined as T, etag, correlationId }
  let body: unknown
  try {
    body = await response.json()
  } catch {
    if (response.ok) throw new ApiFailure('Unexpected response format.', response.status, correlationId)
  }
  if (!response.ok) {
    const detail = isErrorBody(body) ? body : undefined
    const delay = response.headers.get('Retry-After')
    throw new ApiFailure(detail?.message ?? 'Request failed.', response.status,
      correlationId ?? detail?.correlationId ?? null, delay && /^\d+$/.test(delay) ? Number(delay) : null, detail)
  }
  return { data: body as T, etag, correlationId }
}

export async function apiFetch<T>(route: string, options: ApiOptions = {}): Promise<T> {
  return (await apiFetchWithMeta<T>(route, options)).data
}
