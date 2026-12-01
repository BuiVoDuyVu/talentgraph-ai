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

export type ExperienceBand = 'ENTRY' | 'MID' | 'SENIOR'
export type FactType = 'SKILL' | 'EXPERIENCE' | 'EDUCATION' | 'PROJECT' | 'CERTIFICATE' | 'LANGUAGE'
export type AssertionStatus = 'SUPPORTED' | 'CONFIRMED_MISSING'
export type ProvenanceKind = 'EXTRACTION_ACCEPTED' | 'OWNER_AUTHORED'
export type FactAction = 'ACCEPT_FROM_CV' | 'KEEP_INDEPENDENTLY' | 'MANUAL'
export type ReasonCode = 'POLICY_VIOLATION' | 'SYNTHETIC_CHECK_FAILED' | 'CONTENT_REVIEW_CLEARED' | 'ACCESS_RESTORED'

export interface ProfileFact {
  factId: string
  factType: FactType
  value: string
  assertionStatus: AssertionStatus
  canonicalSkillId: string | null
  taxonomyVersion: string | null
  provenanceKind: ProvenanceKind
  extractionId: string | null
  evidencePath: string | null
}

export interface Profile {
  profileId: string
  revision: number
  headline: string
  location: string | null
  experienceBand: ExperienceBand | null
  syntheticFixture: boolean
  discoveryOptIn: boolean
  facts: ProfileFact[]
}

export interface FactResult {
  revision: number
  fact: ProfileFact
}

export interface AccountControlView {
  accountId: string
  role: 'CANDIDATE' | 'RECRUITER' | 'ADMIN'
  enabled: boolean
  sessionEpoch: number
}

export interface AccountResultView extends AccountControlView {
  auditId: string
}

export interface AuditEventView {
  auditId: string
  action: string
  targetKind: string
  targetToken: string
  correlationId: string
  reasonCode: ReasonCode
  occurredAt: string
}
