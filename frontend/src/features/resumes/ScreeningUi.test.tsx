import { afterEach, expect, test, vi } from "vitest";
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { AuthProvider } from "../auth/AuthProvider";
import { WorkspaceRoutes } from "../../routes/WorkspaceRoutes";

const candAccountId = "11111111-1111-4111-8111-111111111111";
const profileId = "22222222-2222-4222-8222-222222222222";
const resumeValidId = "33333333-3333-4333-8333-333333333333";
const resumeNeedsReviewId = "44444444-4444-4444-8444-444444444444";
const jobValidId = "55555555-5555-4555-8555-555555555555";
const jobReviewId = "66666666-6666-4666-8666-666666666666";
const jobQuarId = "77777777-7777-4777-8777-777777777777";
const resumeQuarId = "88888888-8888-4888-8888-888888888888";
const recAccountId = "99999999-9999-4999-8999-999999999999";
const companyId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa";
const postingJobId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb";
const adminAccountId = "cccccccc-cccc-4ccc-8ccc-cccccccccccc";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

test("C3 renders screeningStatus badge, inspects redacted Stage 1 screening with non-hiring readability label, and focuses file input on revised upload", async () => {
  vi.stubGlobal(
    "fetch",
    vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = typeof input === "string" ? input : input.toString();
      const method = (init?.method ?? "GET").toUpperCase();
      if (url === "/api/v1/auth/sessions/refresh") {
        return Response.json({
          actor: { accountId: candAccountId, role: "CANDIDATE" },
          accessToken: "tok-cand",
          expiresAt: new Date(Date.now() + 600_000).toISOString(),
        });
      }
      if (url === "/api/v1/me/dashboard") {
        return Response.json({ submitted: 0, inReview: 0, offered: 0, rejected: 0 });
      }
      if (
        url.startsWith("/api/v1/saved-jobs") ||
        url.startsWith("/api/v1/me/applications") ||
        url.startsWith("/api/v1/recommendations/jobs") ||
        url.startsWith("/api/v1/cleanups")
      ) {
        return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
      }
      if (url === "/api/v1/profile" && method === "GET") {
        return Response.json(
          {
            profileId,
            revision: 0,
            headline: "Backend Intern",
            location: "HCMC",
            experienceBand: "ENTRY",
            syntheticFixture: true,
            discoveryOptIn: false,
            facts: [],
          },
          { headers: { ETag: '"0"' } },
        );
      }
      if (url.startsWith("/api/v1/resumes?") && method === "GET") {
        return Response.json({
          items: [
            {
              resumeId: resumeValidId,
              uploadedAt: "2026-12-02T07:00:00Z",
              byteSize: 4096,
              processingJobId: jobValidId,
              mediaType: "application/pdf",
              state: "COMPLETED",
              screeningStatus: "DUPLICATE",
            },
            {
              resumeId: resumeNeedsReviewId,
              uploadedAt: "2026-12-02T07:05:00Z",
              byteSize: 2048,
              processingJobId: jobReviewId,
              mediaType: "application/pdf",
              state: "FAILED",
              screeningStatus: "NEEDS_REVIEW",
            },
          ],
          page: { limit: 20, hasMore: false, nextCursor: null },
        });
      }
      if (url === `/api/v1/resumes/${resumeValidId}/screening` && method === "GET") {
        return Response.json({
          resumeId: resumeValidId,
          processingJobId: jobValidId,
          screeningStatus: "DUPLICATE",
          reasonCodes: ["EXACT_BINARY_DUPLICATE"],
          evidenceSummary: "Exact duplicate of an existing non-revoked resume under the same profile.",
          qualityScore: 88,
          confidenceLevel: "HIGH",
          ruleVersion: "stage1-v2.0.0",
          processingDurationMs: 12,
          retryEligible: false,
          humanReviewRequired: false,
          stage2Eligible: false,
          duplicateOfResumeId: resumeNeedsReviewId,
          reviewedAt: null,
          updatedAt: "2026-12-02T07:00:01Z",
        });
      }
      if (url === `/api/v1/resumes/${resumeNeedsReviewId}/screening` && method === "GET") {
        return Response.json({
          resumeId: resumeNeedsReviewId,
          processingJobId: jobReviewId,
          screeningStatus: "NEEDS_REVIEW",
          reasonCodes: ["SHORT_OR_JUNIOR_REVIEW"],
          evidenceSummary: "Extracted text is brief; routed for human review or candidate resubmission.",
          qualityScore: 42,
          confidenceLevel: "MEDIUM",
          ruleVersion: "stage1-v2.0.0",
          processingDurationMs: 9,
          retryEligible: false,
          humanReviewRequired: true,
          stage2Eligible: false,
          duplicateOfResumeId: null,
          reviewedAt: null,
          updatedAt: "2026-12-02T07:05:01Z",
        });
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    }),
  );

  render(
    <MemoryRouter initialEntries={["/candidate"]}>
      <AuthProvider>
        <WorkspaceRoutes />
      </AuthProvider>
    </MemoryRouter>,
  );
  const user = userEvent.setup();

  expect(await screen.findByText("Duplicate reused")).toBeVisible();
  expect(screen.getByText("Needs review")).toBeVisible();

  await user.click(
    screen.getByRole("button", { name: `Inspect Stage 1 screening for resume ${resumeValidId}` }),
  );
  expect(await screen.findByText(/Document readability score \(not hiring score\):/i)).toBeVisible();
  expect(screen.getByText("88 / 100")).toBeVisible();
  expect(screen.getByText(/reused with zero redundant AI spend/i)).toBeVisible();
  expect(screen.getByRole("list", { name: "Screening reason codes" })).toHaveTextContent(
    "EXACT_BINARY_DUPLICATE",
  );

  await user.click(
    screen.getByRole("button", { name: `Upload revised synthetic CV for resume ${resumeNeedsReviewId}` }),
  );
  expect(screen.getByLabelText(/Synthetic PDF or DOCX fixture/i)).toHaveFocus();
});

test("R1/R2 loads scoped JobScreeningSummary strip for an authorized company job", async () => {
  vi.stubGlobal(
    "fetch",
    vi.fn(async (input: RequestInfo | URL) => {
      const url = typeof input === "string" ? input : input.toString();
      if (url === "/api/v1/auth/sessions/refresh") {
        return Response.json({
          actor: { accountId: recAccountId, role: "RECRUITER" },
          accessToken: "tok-rec",
          expiresAt: new Date(Date.now() + 600_000).toISOString(),
        });
      }
      if (url.startsWith("/api/v1/me/companies")) {
        return Response.json({
          items: [{ companyId, name: "Screening Tech", description: "Synthetic Co", revision: 0 }],
          page: { limit: 20, hasMore: false, nextCursor: null },
        });
      }
      if (url.startsWith(`/api/v1/companies/${companyId}/jobs?`)) {
        return Response.json({
          items: [
            {
              jobId: postingJobId,
              companyId,
              title: "Java Intern",
              description: "Desc",
              requirementsText: "Java",
              requirements: [],
              location: "HCMC",
              employmentType: "INTERN",
              experienceBand: "ENTRY",
              state: "PUBLISHED",
              rowRevision: 1,
              contentRevision: 0,
              clearedContentRevision: 0,
              publishedAt: "2026-12-02T06:00:00Z",
              closedAt: null,
            },
          ],
          page: { limit: 20, hasMore: false, nextCursor: null },
        });
      }
      if (url === `/api/v1/companies/${companyId}/jobs/${postingJobId}/screening-summary`) {
        return Response.json({
          jobId: postingJobId,
          totalApplications: 5,
          validEligibleApplicantCount: 3,
          pendingOrReviewCount: 1,
          nonEligibleOrDetachedCount: 1,
        });
      }
      if (url === `/api/v1/companies/${companyId}/dashboard`) {
        return Response.json({ submitted: 5, inReview: 0, offered: 0, rejected: 0 });
      }
      if (
        url.startsWith(`/api/v1/companies/${companyId}/applications`) ||
        url.startsWith(`/api/v1/companies/${companyId}/shortlist`)
      ) {
        return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
      }
      throw new Error(`Unexpected fetch: ${url}`);
    }),
  );

  render(
    <MemoryRouter initialEntries={["/recruiter"]}>
      <AuthProvider>
        <WorkspaceRoutes />
      </AuthProvider>
    </MemoryRouter>,
  );
  const user = userEvent.setup();

  const summaryBtn = await screen.findByRole("button", { name: "Load screening summary for Java Intern" });
  await user.click(summaryBtn);

  const strip = await screen.findByRole("region", { name: "Screening summary for Java Intern" });
  expect(strip).toHaveTextContent("Applications: 5");
  expect(strip).toHaveTextContent("Valid Stage 1 CVs: 3");
  expect(strip).toHaveTextContent("Pending / review: 1");
  expect(strip).toHaveTextContent("Non-eligible / detached: 1");
});

test("A2 renders screening telemetry, disables Stage 2 approval for quarantined items, approves NEEDS_REVIEW with expectedProcessingJobId, and refreshes audit events", async () => {
  let decided = false;
  let capturedBody: Record<string, unknown> | null = null;
  let auditLoads = 0;

  vi.stubGlobal(
    "fetch",
    vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = typeof input === "string" ? input : input.toString();
      const method = (init?.method ?? "GET").toUpperCase();
      if (url === "/api/v1/auth/sessions/refresh") {
        return Response.json({
          actor: { accountId: adminAccountId, role: "ADMIN" },
          accessToken: "tok-adm",
          expiresAt: new Date(Date.now() + 600_000).toISOString(),
        });
      }
      if (url.startsWith("/api/v1/admin/moderation/")) {
        return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
      }
      if (url.startsWith("/api/v1/admin/audit-events")) {
        auditLoads++;
        return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
      }
      if (url === "/api/v1/admin/screening/summary") {
        return Response.json({
          countsByStatus: {
            PENDING_SCREENING: 0,
            VALID: decided ? 2 : 1,
            INVALID_FILE: 0,
            QUARANTINED: 1,
            DUPLICATE: 0,
            SUSPECTED_SPAM: 0,
            NEEDS_REVIEW: decided ? 0 : 1,
            PROCESSING_FAILED: 0,
          },
          pendingHumanReviewCount: decided ? 1 : 2,
          stage1BlockedOrReusedCount: decided ? 1 : 2,
          stage2EligibleCount: decided ? 2 : 1,
          medianProcessingDurationMs: 18,
        });
      }
      if (url.startsWith("/api/v1/admin/screening/review-queue")) {
        const items = [
          {
            resumeId: resumeQuarId,
            processingJobId: jobQuarId,
            profileRef: "profile_aaaa1111bbbb",
            screeningStatus: "QUARANTINED",
            reasonCodes: ["ACTIVE_CONTENT_BLOCKED"],
            evidenceSummary: "Blocked active content quarantined.",
            qualityScore: null,
            confidenceLevel: "HIGH",
            ruleVersion: "stage1-v2.0.0",
            humanReviewRequired: true,
            stage2Eligible: false,
            reviewDecision: null,
            reviewReasonCode: null,
            reviewedAt: null,
            updatedAt: "2026-12-02T07:10:00Z",
          },
          ...(!decided
            ? [
                {
                  resumeId: resumeNeedsReviewId,
                  processingJobId: jobReviewId,
                  profileRef: "profile_cccc2222dddd",
                  screeningStatus: "NEEDS_REVIEW",
                  reasonCodes: ["SHORT_OR_JUNIOR_REVIEW"],
                  evidenceSummary: "Brief resume routed for human review.",
                  qualityScore: 55,
                  confidenceLevel: "MEDIUM",
                  ruleVersion: "stage1-v2.0.0",
                  humanReviewRequired: true,
                  stage2Eligible: false,
                  reviewDecision: null,
                  reviewReasonCode: null,
                  reviewedAt: null,
                  updatedAt: "2026-12-02T07:05:00Z",
                },
              ]
            : []),
        ];
        return Response.json({ items, page: { limit: 20, hasMore: false, nextCursor: null } });
      }
      if (url === `/api/v1/admin/screening/${resumeNeedsReviewId}/decision` && method === "POST") {
        capturedBody = JSON.parse(String(init?.body ?? "{}")) as Record<string, unknown>;
        decided = true;
        return Response.json({
          resumeId: resumeNeedsReviewId,
          processingJobId: "eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee",
          profileRef: "profile_cccc2222dddd",
          screeningStatus: "VALID",
          reasonCodes: ["SHORT_OR_JUNIOR_REVIEW", "HUMAN_APPROVED_FOR_STAGE2"],
          evidenceSummary: "Approved by human reviewer for Stage 2 processing.",
          qualityScore: 55,
          confidenceLevel: "MEDIUM",
          ruleVersion: "stage1-v2.0.0",
          humanReviewRequired: false,
          stage2Eligible: true,
          reviewDecision: "APPROVE_FOR_STAGE2",
          reviewReasonCode: "HUMAN_VERIFIED_VALID",
          reviewedAt: "2026-12-02T07:15:00Z",
          updatedAt: "2026-12-02T07:15:00Z",
        });
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    }),
  );

  render(
    <MemoryRouter initialEntries={["/admin"]}>
      <AuthProvider>
        <WorkspaceRoutes />
      </AuthProvider>
    </MemoryRouter>,
  );
  const user = userEvent.setup();

  expect(await screen.findByText(/Stage 1 CV screening & human review queue \(A2\)/i)).toBeVisible();
  expect(await screen.findByRole("list", { name: "Stage 1 counts by screening status" })).toBeVisible();
  expect(await screen.findByText(/Blocked from Stage 2 approval/i)).toBeVisible();
  expect(
    screen.queryByRole("button", { name: `Approve resume ${resumeQuarId.slice(0, 8)} for Stage 2` }),
  ).toBeNull();

  const approveBtn = await screen.findByRole("button", {
    name: `Approve resume ${resumeNeedsReviewId.slice(0, 8)} for Stage 2`,
  });
  await user.click(approveBtn);

  expect(await screen.findByText(/Approved resume for Stage 2 \(VALID\) and audited/i)).toBeVisible();
  expect(capturedBody).toEqual({
    expectedProcessingJobId: jobReviewId,
    decision: "APPROVE_FOR_STAGE2",
    reasonCode: "HUMAN_VERIFIED_VALID",
  });
  await waitFor(() => expect(auditLoads).toBeGreaterThanOrEqual(2));
});
