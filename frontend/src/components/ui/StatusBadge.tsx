import {
  Check,
  CircleHelp,
  Compass,
  FileCheck,
  FileInput,
  FileSearch,
  ListFilter,
  Sparkles,
  X,
} from "lucide-react";

const positive = "bg-emerald-soft text-emerald-text";
const negative = "bg-error-soft text-error-text";
const neutral = "bg-surface-subtle text-text-primary";
const accent = "bg-lavender text-violet-dark";
const warning = "bg-warning-soft text-warning-text";
const statuses = {
  CANDIDATE: [Check, "Candidate", neutral],
  RECRUITER: [Check, "Recruiter", neutral],
  ADMIN: [Check, "Admin", neutral],
  SUPPORTED: [Check, "Supported", positive],
  CONFIRMED_MISSING: [X, "Confirmed missing", negative],
  UNKNOWN: [CircleHelp, "Unknown", neutral],
  AVAILABLE: [Check, "Available", positive],
  UNAVAILABLE: [CircleHelp, "Unavailable", warning],
  HYBRID: [Sparkles, "Hybrid RRF", accent],
  SEMANTIC_ONLY: [Compass, "Semantic only", accent],
  KEYWORD_ONLY: [ListFilter, "Keyword only", neutral],
  KEYWORD_FALLBACK: [ListFilter, "Keyword fallback", warning],
  SUBMITTED: [FileInput, "Submitted", neutral],
  IN_REVIEW: [FileSearch, "In review", accent],
  OFFERED: [FileCheck, "Offered", positive],
  REJECTED: [X, "Rejected", negative],
  DRAFT: [FileInput, "Draft", warning],
  PUBLISHED: [FileCheck, "Published", positive],
  CLOSED: [X, "Closed", neutral],
  ENTRY: [ListFilter, "Entry", neutral],
  MID: [ListFilter, "Mid", accent],
  SENIOR: [ListFilter, "Senior", accent],
  INTERN: [ListFilter, "Intern", neutral],
  FULL_TIME: [ListFilter, "Full-time", neutral],
  PART_TIME: [ListFilter, "Part-time", neutral],
  CONTRACT: [ListFilter, "Contract", neutral],
  REQUIRED: [Check, "Required", accent],
  PREFERRED: [CircleHelp, "Preferred", neutral],
  REVOKED: [X, "History frozen", warning],
  PENDING: [FileInput, "Pending", neutral],
  PROCESSING: [FileSearch, "Processing", accent],
  IN_PROGRESS: [FileSearch, "In progress", accent],
  COMPLETED: [FileCheck, "Completed", positive],
  DONE: [Check, "Done", positive],
  FAILED: [X, "Failed", negative],
  CANCELLED: [X, "Cancelled", warning],
  PENDING_SCREENING: [FileInput, "Pending screening", neutral],
  VALID: [FileCheck, "Stage 1 valid", positive],
  INVALID_FILE: [X, "Invalid file", warning],
  QUARANTINED: [X, "Quarantined", negative],
  DUPLICATE: [FileInput, "Duplicate reused", neutral],
  SUSPECTED_SPAM: [CircleHelp, "Suspected spam", warning],
  NEEDS_REVIEW: [FileSearch, "Needs review", accent],
  PROCESSING_FAILED: [X, "Screening failed", negative],
  MAPPED: [Check, "Mapped skill", positive],
  AMBIGUOUS: [CircleHelp, "Ambiguous skill", warning],
  UNMAPPED: [ListFilter, "Unmapped skill", neutral],
  HELD: [FileInput, "Held", neutral],
  DISPATCHING: [FileSearch, "Dispatching", accent],
  UNCERTAIN: [CircleHelp, "Uncertain", warning],
  SETTLED: [Check, "Settled", positive],
  RELEASED: [Check, "Released", neutral],
} as const;

export function StatusBadge({ status }: { status: keyof typeof statuses }) {
  const [Icon, label, tone] = statuses[status];
  return (
    <span className={"chip " + tone}>
      <Icon size={15} aria-hidden="true" />
      {label}
    </span>
  );
}
