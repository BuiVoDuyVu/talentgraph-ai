export const errorCodes = [
  "INVALID_REQUEST",
  "INVALID_CURSOR",
  "UNAUTHENTICATED",
  "ROLE_DENIED",
  "NOT_FOUND",
  "REVISION_CONFLICT",
  "INTENT_CONFLICT",
  "INVALID_STATE",
  "APPLICATION_HISTORY_FROZEN",
  "EXTRACTION_PENDING",
  "OVERSIZED",
  "UNSUPPORTED_MEDIA",
  "INVALID_VALUE",
  "INVALID_EDGE",
  "INVALID_EVIDENCE",
  "RATE_LIMITED",
  "SEARCH_UNAVAILABLE",
  "TEMPORARILY_UNAVAILABLE",
] as const;

export type ApiErrorCode = (typeof errorCodes)[number];
export interface ApiErrorResponse {
  status: number;
  errorCode: ApiErrorCode;
  message: string;
  correlationId: string;
  timestamp: string;
  path: string;
  retryable: boolean;
  fieldErrors?: { field: string; code: string }[];
}
export interface HealthResponse {
  status: "UP" | "READY";
}
export interface Page<T> {
  items: T[];
  page: { limit: number; hasMore: boolean; nextCursor: string | null };
}
export type BudgetAlertLevel = "NONE" | "ALERT_25" | "ALERT_50" | "ALERT_75" | "ALERT_90" | "HARD_STOP_100";
export type CostEntryState = "HELD" | "DISPATCHING" | "UNCERTAIN" | "SETTLED" | "RELEASED";
export interface AiUsageEnvelope {
  envelopeId: string;
  purpose: string;
  ceilingUsd: string;
  settledUsd: string;
  outstandingHoldsUsd: string;
  remainingAllowanceUsd: string;
}
export interface AiUsageSummary {
  projectCapUsd: string;
  settledUsd: string;
  outstandingHoldsUsd: string;
  remainingAllowanceUsd: string;
  executionGateEnabled: boolean;
  reconciled: boolean;
  providerMode: "mock" | "openai";
  paidDispatchEnabled: boolean;
  utilizationPercent: string;
  alertLevel: BudgetAlertLevel;
  hardStopActive: boolean;
  averageCostPerScreenedResumeUsd: string;
  stage1AvoidedAiCalls: number;
  envelopes: AiUsageEnvelope[];
}
export interface AiUsageCostEntry {
  kind: "AI_EXTRACTION" | "AI_EMBEDDING" | "NON_AI_IMPORT";
  envelopeId: string | null;
  occurredAt: string;
  operationKey: string;
  state: CostEntryState;
  provider: string | null;
  modelVersion: string | null;
  inputTokens: number | null;
  outputTokens: number | null;
  reservedMaxUsd: string;
  actualSettledUsd: string | null;
}
export type RetrievalMode = "HYBRID" | "SEMANTIC_ONLY" | "KEYWORD_FALLBACK" | "KEYWORD_ONLY";
export type SearchMode = "HYBRID" | "SEMANTIC_ONLY" | "KEYWORD_ONLY";

export interface SearchResponse<T> extends Page<T> {
  retrievalMode: RetrievalMode;
  degraded: boolean;
  degradedReason: string | null;
  scoringVersion: string;
  modelVersion: string | null;
}

export type MatchComponentStatus = "AVAILABLE" | "UNKNOWN" | "UNAVAILABLE";

export interface MatchComponent {
  status: MatchComponentStatus;
  score: number | null;
  reason: string;
  evidence: string[];
}

export interface RecommendationView {
  job: JobPublic;
  fit: MatchComponent;
  scoringVersion: string;
}

export type SkillGapStatus = "SUPPORTED" | "CONFIRMED_MISSING" | "UNKNOWN";

export interface SkillGapView {
  canonicalSkillId: string;
  taxonomyVersion: string;
  status: SkillGapStatus;
  reason: string;
  learningDirection: string | null;
}

export interface MatchExplanationView {
  jobId: string;
  scoringVersion: string;
  components: {
    skill: MatchComponent;
    semantic: MatchComponent;
    experience: MatchComponent;
    other: MatchComponent;
  };
  gaps: SkillGapView[];
}

export type ExperienceBand = "ENTRY" | "MID" | "SENIOR";
export type EmploymentType = "INTERN" | "FULL_TIME" | "PART_TIME" | "CONTRACT";
export type JobState = "DRAFT" | "PUBLISHED" | "CLOSED";
export type ApplicationStage = "SUBMITTED" | "IN_REVIEW" | "OFFERED" | "REJECTED";
export type RequirementPriority = "REQUIRED" | "PREFERRED";
export type FactType = "SKILL" | "EXPERIENCE" | "EDUCATION" | "PROJECT" | "CERTIFICATE" | "LANGUAGE";
export type AssertionStatus = "SUPPORTED" | "CONFIRMED_MISSING";
export type ProvenanceKind = "EXTRACTION_ACCEPTED" | "OWNER_AUTHORED";
export type FactAction = "ACCEPT_FROM_CV" | "KEEP_INDEPENDENTLY" | "MANUAL";
export type ReasonCode =
  | "POLICY_VIOLATION"
  | "SYNTHETIC_CHECK_FAILED"
  | "CONTENT_REVIEW_CLEARED"
  | "ACCESS_RESTORED"
  | "HUMAN_VERIFIED_VALID"
  | "CONFIRMED_SPAM"
  | "CONFIRMED_UNSAFE"
  | "CONFIRMED_INVALID_FILE"
  | "CONFIRMED_NON_RESUME";

export interface ProfileFact {
  factId: string;
  factType: FactType;
  value: string;
  assertionStatus: AssertionStatus;
  canonicalSkillId: string | null;
  taxonomyVersion: string | null;
  provenanceKind: ProvenanceKind;
  extractionId: string | null;
  evidencePath: string | null;
}

export interface Profile {
  profileId: string;
  revision: number;
  headline: string;
  location: string | null;
  experienceBand: ExperienceBand | null;
  syntheticFixture: boolean;
  discoveryOptIn: boolean;
  facts: ProfileFact[];
}

export interface FactResult {
  revision: number;
  fact: ProfileFact;
}

export interface AccountControlView {
  accountId: string;
  role: "CANDIDATE" | "RECRUITER" | "ADMIN";
  enabled: boolean;
  sessionEpoch: number;
}

export interface AccountResultView extends AccountControlView {
  auditId: string;
}

export interface AuditEventView {
  auditId: string;
  action: string;
  targetKind: string;
  targetToken: string;
  correlationId: string;
  reasonCode: ReasonCode;
  occurredAt: string;
}

export interface CompanyPublic {
  companyId: string;
  name: string;
  description: string;
}

export interface CompanyView extends CompanyPublic {
  revision: number;
}

export interface CompanyControlView {
  companyId: string;
  name: string;
  enabled: boolean;
  revision: number;
}

export interface CompanyResultView extends CompanyControlView {
  auditId: string;
}

export interface JobRequirement {
  canonicalSkillId: string;
  taxonomyVersion: string;
  priority: RequirementPriority;
  minimumLevel?: string | null;
}

export interface JobPublic {
  jobId: string;
  companyId: string;
  title: string;
  description: string;
  requirementsText: string;
  requirements: JobRequirement[];
  location: string;
  employmentType: EmploymentType;
  experienceBand: ExperienceBand;
  publishedAt: string;
  contentRevision: number;
}

export interface JobView {
  jobId: string;
  companyId: string;
  title: string;
  description: string;
  requirementsText: string;
  requirements: JobRequirement[];
  location: string;
  employmentType: EmploymentType;
  experienceBand: ExperienceBand;
  state: JobState;
  rowRevision: number;
  contentRevision: number;
  clearedContentRevision: number | null;
  publishedAt: string | null;
  closedAt: string | null;
}

export interface JobModerationResultView {
  jobId: string;
  state: JobState;
  rowRevision: number;
  contentRevision: number;
  clearedContentRevision: number | null;
  auditId: string;
}

export interface StageEventView {
  revision: number;
  priorStage: ApplicationStage | null;
  stage: ApplicationStage;
  actorKind: "CANDIDATE" | "RECRUITER";
  occurredAt: string;
}

export interface ApplicationView {
  applicationId: string;
  jobId: string;
  stage: ApplicationStage;
  revision: number;
  submittedAt: string;
  subjectRevoked: boolean;
  history: StageEventView[];
}

export interface DashboardCounts {
  submitted: number;
  inReview: number;
  offered: number;
  rejected: number;
}

export interface ProjectedSkill {
  canonicalSkillId: string;
  taxonomyVersion: string;
  value: string;
}

export interface ProfileProjection {
  profileId: string;
  headline: string;
  location: string | null;
  experienceBand: ExperienceBand | null;
  skills: ProjectedSkill[];
}

export type ProcessingState = "PENDING" | "PROCESSING" | "COMPLETED" | "FAILED" | "CANCELLED";
export type ProcessingFailureCode =
  | "SCAN_ONLY_UNSUPPORTED"
  | "CORRUPT_ARCHIVE"
  | "OVERSIZED"
  | "UNSAFE_CONTENT"
  | "INVALID_EXTRACTION"
  | "ATTEMPTS_EXHAUSTED";

export type ScreeningStatus =
  | "PENDING_SCREENING"
  | "VALID"
  | "INVALID_FILE"
  | "QUARANTINED"
  | "DUPLICATE"
  | "SUSPECTED_SPAM"
  | "NEEDS_REVIEW"
  | "PROCESSING_FAILED";

export type ConfidenceLevel = "HIGH" | "MEDIUM" | "LOW";
export type ScreeningDecision = "APPROVE_FOR_STAGE2" | "CONFIRM_NON_ELIGIBLE";

export interface ResumeView {
  resumeId: string;
  uploadedAt: string;
  byteSize: number;
  processingJobId: string;
  mediaType: "application/pdf" | "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
  state: ProcessingState;
  screeningStatus?: ScreeningStatus | null;
}

export interface ScreeningView {
  resumeId: string;
  processingJobId: string;
  screeningStatus: ScreeningStatus;
  reasonCodes: string[];
  evidenceSummary: string;
  qualityScore: number | null;
  confidenceLevel: ConfidenceLevel;
  ruleVersion: string;
  processingDurationMs: number | null;
  retryEligible: boolean;
  humanReviewRequired: boolean;
  stage2Eligible: boolean;
  duplicateOfResumeId: string | null;
  reviewedAt: string | null;
  updatedAt: string;
}

export interface ScreeningReviewItem {
  resumeId: string;
  processingJobId: string;
  profileRef: string;
  screeningStatus: ScreeningStatus;
  reasonCodes: string[];
  evidenceSummary: string;
  qualityScore: number | null;
  confidenceLevel: ConfidenceLevel;
  ruleVersion: string;
  humanReviewRequired: boolean;
  stage2Eligible: boolean;
  reviewDecision: ScreeningDecision | null;
  reviewReasonCode: string | null;
  reviewedAt: string | null;
  updatedAt: string;
}

export interface ScreeningSummary {
  countsByStatus: Record<ScreeningStatus, number>;
  pendingHumanReviewCount: number;
  stage1BlockedOrReusedCount: number;
  stage2EligibleCount: number;
  medianProcessingDurationMs: number | null;
}

export interface JobScreeningSummary {
  jobId: string;
  totalApplications: number;
  validEligibleApplicantCount: number;
  pendingOrReviewCount: number;
  nonEligibleOrDetachedCount: number;
}

export interface ProcessingView {
  jobId: string;
  resumeId: string;
  state: ProcessingState;
  attemptCount: number;
  failureCode: ProcessingFailureCode | null;
}

export type CleanupScope = "PROFILE" | "RESUME";
export type CleanupState = "PENDING" | "IN_PROGRESS" | "FAILED" | "COMPLETED";
export type CleanupStepStatus = "PENDING" | "DONE" | "FAILED";

export interface CleanupStep {
  name: "SOURCE" | "DERIVED" | "PROJECTIONS";
  status: CleanupStepStatus;
}

export interface CleanupReceipt {
  cleanupId: string;
  targetScope: CleanupScope;
  targetId: string;
  state: CleanupState;
  steps: CleanupStep[];
  requestedAt: string;
  completedAt: string | null;
}

export type SkillAmbiguityStatus = "MAPPED" | "AMBIGUOUS" | "UNMAPPED";

export interface EvidenceSpan {
  path: string;
  start: number;
  end: number;
}

export interface ExtractionSuggestion {
  factType: FactType;
  value: string;
  originalTerm: string;
  canonicalSkillId: string | null;
  taxonomyVersion: string | null;
  ambiguityStatus: SkillAmbiguityStatus | null;
  evidence: EvidenceSpan[];
}

export interface ExtractionView {
  schemaVersion: string;
  extractionId: string;
  sourceRevision: number;
  promptVersion: string;
  modelVersion: string;
  taxonomyVersion: string;
  suggestions: ExtractionSuggestion[];
  unknownFields: FactType[];
}
