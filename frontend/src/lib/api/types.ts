export const errorCodes = [
  'INVALID_REQUEST',
  'INVALID_CURSOR',
  'UNAUTHENTICATED',
  'ROLE_DENIED',
  'NOT_FOUND',
  'REVISION_CONFLICT',
  'INTENT_CONFLICT',
  'INVALID_STATE',
  'APPLICATION_HISTORY_FROZEN',
  'EXTRACTION_PENDING',
  'OVERSIZED',
  'UNSUPPORTED_MEDIA',
  'INVALID_VALUE',
  'INVALID_EDGE',
  'INVALID_EVIDENCE',
  'RATE_LIMITED',
  'SEARCH_UNAVAILABLE',
  'TEMPORARILY_UNAVAILABLE',
] as const

export type ApiErrorCode = typeof errorCodes[number]
export interface ApiErrorResponse {
  status: number
  errorCode: ApiErrorCode
  message: string
  correlationId: string
  timestamp: string
  path: string
  retryable: boolean
  fieldErrors?: { field: string; code: string }[]
}
export interface HealthResponse { status: "UP" | "READY" }
export interface Page<T> { items: T[]; page: { limit: number; hasMore: boolean; nextCursor: string | null } }
export type RetrievalMode = "HYBRID" | "SEMANTIC_ONLY" | "KEYWORD_FALLBACK" | "KEYWORD_ONLY"
