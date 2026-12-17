import { afterEach, expect, test, vi } from "vitest";
import { cleanup, render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { AuthProvider } from "../auth/AuthProvider";
import { WorkspaceRoutes } from "../../routes/WorkspaceRoutes";

const candAccountId = "11111111-1111-4111-8111-111111111111";
const profileId = "22222222-2222-4222-8222-222222222222";
const resumeId = "33333333-3333-4333-8333-333333333333";
const jobId = "44444444-4444-4444-8444-444444444444";
const javaSkillId = "00000000-0000-0000-0000-000000000003";
const springBootId = "00000000-0000-0000-0000-000000000002";
const factAcceptedId = "55555555-5555-4555-8555-555555555555";
const factIndependentId = "66666666-6666-4666-8666-666666666666";

const sampleExtraction = {
  schemaVersion: "extract-1",
  extractionId: jobId,
  sourceRevision: 0,
  promptVersion: "extract-prompt-1",
  modelVersion: "mock:extract-v1",
  taxonomyVersion: "demo-1",
  suggestions: [
    {
      factType: "SKILL",
      value: "Java",
      originalTerm: "Java",
      canonicalSkillId: javaSkillId,
      taxonomyVersion: "demo-1",
      ambiguityStatus: "MAPPED",
      evidence: [{ path: "/text", start: 8, end: 12 }],
    },
    {
      factType: "SKILL",
      value: "Docker",
      originalTerm: "Docker",
      canonicalSkillId: null,
      taxonomyVersion: "demo-1",
      ambiguityStatus: "UNMAPPED",
      evidence: [{ path: "/text", start: 44, end: 50 }],
    },
    {
      factType: "EXPERIENCE",
      value: "Built modular REST APIs with Flyway migrations.",
      originalTerm: "Built modular REST APIs with Flyway migrations.",
      canonicalSkillId: null,
      taxonomyVersion: null,
      ambiguityStatus: null,
      evidence: [{ path: "/text", start: 69, end: 116 }],
    },
  ],
  unknownFields: ["PROJECT", "CERTIFICATE", "LANGUAGE"],
};

const normalizedExtraction = {
  ...sampleExtraction,
  taxonomyVersion: "mvp-1",
  suggestions: [
    {
      ...sampleExtraction.suggestions[0],
      taxonomyVersion: "mvp-1",
      canonicalSkillId: springBootId,
      value: "Spring Boot",
      originalTerm: "springboot",
    },
    {
      ...sampleExtraction.suggestions[1],
      taxonomyVersion: "mvp-1",
      ambiguityStatus: "AMBIGUOUS",
      value: "Spring",
      originalTerm: "Spring",
    },
  ],
};

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

function baseCandidateRoutes(url: string, method: string, profileRevision = 0): Response | null {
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
        revision: profileRevision,
        headline: "Backend Intern",
        location: "HCMC",
        experienceBand: "ENTRY",
        syntheticFixture: true,
        discoveryOptIn: false,
        facts: [],
      },
      { headers: { ETag: `"${profileRevision}"` } },
    );
  }
  if (url.startsWith("/api/v1/resumes?") && method === "GET") {
    return Response.json({
      items: [
        {
          resumeId,
          uploadedAt: "2026-12-03T10:00:00Z",
          byteSize: 4096,
          processingJobId: jobId,
          mediaType: "application/pdf",
          state: "COMPLETED",
          screeningStatus: "VALID",
        },
      ],
      page: { limit: 20, hasMore: false, nextCursor: null },
    });
  }
  return null;
}

test("C4 renders dark navy-deep Evidence Inspector, supports ACCEPT_FROM_CV & KEEP_INDEPENDENTLY, disables unmapped skills, and restores focus on close", async () => {
  const postedBodies: Record<string, unknown>[] = [];
  vi.stubGlobal(
    "fetch",
    vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = typeof input === "string" ? input : input.toString();
      const method = (init?.method ?? "GET").toUpperCase();
      const base = baseCandidateRoutes(url, method, 0);
      if (base) return base;
      if (url === `/api/v1/resumes/${resumeId}/extraction` && method === "GET") {
        return Response.json(sampleExtraction, { headers: { "X-Correlation-Id": "cid-ext-1" } });
      }
      if (url === "/api/v1/profile/facts" && method === "POST") {
        const body = JSON.parse(String(init?.body ?? "{}")) as Record<string, unknown>;
        postedBodies.push(body);
        if (body.action === "ACCEPT_FROM_CV") {
          return Response.json(
            {
              revision: 1,
              fact: {
                factId: factAcceptedId,
                factType: "SKILL",
                value: "Java",
                assertionStatus: "SUPPORTED",
                canonicalSkillId: javaSkillId,
                taxonomyVersion: "demo-1",
                provenanceKind: "EXTRACTION_ACCEPTED",
                extractionId: jobId,
                evidencePath: "/suggestions/0/evidence/0",
              },
            },
            { status: 201, headers: { ETag: '"1"' } },
          );
        }
        return Response.json(
          {
            revision: 2,
            fact: {
              factId: factIndependentId,
              factType: "EXPERIENCE",
              value: "Built modular REST APIs with Flyway migrations.",
              assertionStatus: "SUPPORTED",
              canonicalSkillId: null,
              taxonomyVersion: null,
              provenanceKind: "OWNER_AUTHORED",
              extractionId: null,
              evidencePath: null,
            },
          },
          { status: 201, headers: { ETag: '"2"' } },
        );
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

  const trigger = await screen.findByRole("button", {
    name: `Inspect Stage 2 evidence for resume ${resumeId}`,
  });
  await user.click(trigger);

  const inspector = await screen.findByRole("region", { name: /Evidence Inspector \(C4\)/i });
  expect(inspector).toHaveClass("bg-navy-deep");
  expect(
    within(inspector).getByText(/Stage 1 Quality Gate: VALID → Stage 2 Extraction Complete/i),
  ).toBeVisible();
  expect(within(inspector).getByText("/text [8..12)")).toBeVisible();
  expect(within(inspector).getByText("/text [69..116)")).toBeVisible();
  expect(within(inspector).queryByRole("link", { name: /download/i })).not.toBeInTheDocument();
  expect(within(inspector).queryByRole("button", { name: /download/i })).not.toBeInTheDocument();

  // Unmapped skill cannot be saved as SKILL without canonicalSkillId
  expect(within(inspector).getByRole("button", { name: "Accept Docker from CV" })).toBeDisabled();
  expect(within(inspector).getByRole("button", { name: "Save Docker independently" })).toBeDisabled();
  expect(within(inspector).getByText(/no match in taxonomy demo-1/i)).toBeVisible();
  expect(within(inspector).getByRole("list", { name: "Unknown extraction categories" })).toHaveTextContent(
    "PROJECT",
  );

  // Accept mapped SKILL from CV
  await user.click(within(inspector).getByRole("button", { name: "Accept Java from CV" }));
  expect(await within(inspector).findByText(/Accepted "Java" from CV/i)).toBeVisible();
  expect(postedBodies[0]).toEqual({
    expectedRevision: 0,
    action: "ACCEPT_FROM_CV",
    factType: "SKILL",
    value: "Java",
    assertionStatus: "SUPPORTED",
    canonicalSkillId: javaSkillId,
    taxonomyVersion: "demo-1",
    extractionId: jobId,
    evidencePath: "/suggestions/0/evidence/0",
  });

  // Save EXPERIENCE independently (omitting extractionId, evidencePath, canonicalSkillId, taxonomyVersion)
  await user.click(
    within(inspector).getByRole("button", {
      name: "Save Built modular REST APIs with Flyway migrations. independently",
    }),
  );
  expect(
    await within(inspector).findByText(
      /Saved "Built modular REST APIs with Flyway migrations." independently/i,
    ),
  ).toBeVisible();
  expect(postedBodies[1]).toEqual({
    expectedRevision: 1,
    action: "KEEP_INDEPENDENTLY",
    factType: "EXPERIENCE",
    value: "Built modular REST APIs with Flyway migrations.",
    assertionStatus: "SUPPORTED",
  });

  // Close restores focus to triggering button
  await user.click(within(inspector).getByRole("button", { name: "Close inspector" }));
  expect(trigger).toHaveFocus();
});

function mockNormalizedExtraction(postedBodies: Record<string, unknown>[]) {
  vi.stubGlobal(
    "fetch",
    vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = input.toString();
      const method = (init?.method ?? "GET").toUpperCase();
      const base = baseCandidateRoutes(url, method);
      if (base) return base;
      if (url === `/api/v1/resumes/${resumeId}/extraction`) return Response.json(normalizedExtraction);
      if (url === "/api/v1/profile/facts" && method === "POST") {
        const body = JSON.parse(String(init?.body ?? "{}")) as Record<string, unknown>;
        postedBodies.push(body);
        return Response.json(
          {
            revision: 1,
            fact: { ...body, factId: factAcceptedId, provenanceKind: "EXTRACTION_ACCEPTED" },
          },
          { status: 201, headers: { ETag: '"1"' } },
        );
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    }),
  );
}

async function openNormalizedInspector(user: ReturnType<typeof userEvent.setup>) {
  render(
    <MemoryRouter initialEntries={["/candidate"]}>
      <AuthProvider>
        <WorkspaceRoutes />
      </AuthProvider>
    </MemoryRouter>,
  );
  await user.click(
    await screen.findByRole("button", { name: `Inspect Stage 2 evidence for resume ${resumeId}` }),
  );
  return within(await screen.findByRole("region", { name: /Evidence Inspector \(C4\)/i }));
}

test("C4 saves canonical skill labels, retains verbatim aliases and explains ambiguity", async () => {
  const posted: Record<string, unknown>[] = [];
  mockNormalizedExtraction(posted);
  const user = userEvent.setup();
  const inspector = await openNormalizedInspector(user);
  expect(await inspector.findByText("Original term: springboot")).toBeVisible();
  expect(inspector.getByText(/· Spring Boot/)).toBeVisible();
  expect(inspector.getByText("Ambiguous skill")).toBeVisible();
  expect(inspector.getByText(/matches multiple canonical skills in taxonomy mvp-1/i)).toBeVisible();
  expect(inspector.getByRole("button", { name: "Accept Spring from CV" })).toBeDisabled();
  expect(inspector.getByRole("button", { name: "Save Spring independently" })).toBeDisabled();

  await user.click(inspector.getByRole("button", { name: "Accept Spring Boot from CV" }));
  expect(await inspector.findByText(/Accepted "Spring Boot" from CV/i)).toBeVisible();
  expect(posted).toEqual([
    {
      expectedRevision: 0,
      action: "ACCEPT_FROM_CV",
      factType: "SKILL",
      value: "Spring Boot",
      assertionStatus: "SUPPORTED",
      canonicalSkillId: springBootId,
      taxonomyVersion: "mvp-1",
      extractionId: jobId,
      evidencePath: "/suggestions/0/evidence/0",
    },
  ]);
});

test("C4 handles 409 EXTRACTION_PENDING, 409 INVALID_STATE, 409 REVISION_CONFLICT in-place reload, and rejects malformed spans", async () => {
  let extractionCall = 0;
  let profileRev = 0;
  let postAttempt = 0;

  vi.stubGlobal(
    "fetch",
    vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = typeof input === "string" ? input : input.toString();
      const method = (init?.method ?? "GET").toUpperCase();
      const base = baseCandidateRoutes(url, method, profileRev);
      if (base) return base;
      if (url === `/api/v1/resumes/${resumeId}/extraction` && method === "GET") {
        extractionCall++;
        if (extractionCall === 1) {
          return Response.json(
            {
              status: 409,
              errorCode: "EXTRACTION_PENDING",
              message: "Extraction pending.",
              correlationId: "cid-pend",
              timestamp: "2026-12-03T10:00:00Z",
              path: url,
              retryable: true,
            },
            { status: 409 },
          );
        }
        if (extractionCall === 2) {
          return Response.json(
            {
              status: 409,
              errorCode: "INVALID_STATE",
              message: "No committed extraction.",
              correlationId: "cid-inv",
              timestamp: "2026-12-03T10:00:01Z",
              path: url,
              retryable: false,
            },
            { status: 409 },
          );
        }
        // Third call includes one valid suggestion + one malformed span (must be filtered out)
        return Response.json({
          ...sampleExtraction,
          suggestions: [
            sampleExtraction.suggestions[0],
            {
              factType: "EDUCATION",
              value: "Forged Span Degree",
              originalTerm: "Forged Span Degree",
              canonicalSkillId: null,
              taxonomyVersion: null,
              ambiguityStatus: null,
              evidence: [{ path: "/evil", start: 10, end: 5 }],
            },
          ],
        });
      }
      if (url === "/api/v1/profile/facts" && method === "POST") {
        postAttempt++;
        const body = JSON.parse(String(init?.body ?? "{}")) as Record<string, unknown>;
        if (postAttempt === 1) {
          profileRev = 4;
          return Response.json(
            {
              status: 409,
              errorCode: "REVISION_CONFLICT",
              message: "Stale revision.",
              correlationId: "cid-rev",
              timestamp: "2026-12-03T10:00:02Z",
              path: url,
              retryable: false,
            },
            { status: 409 },
          );
        }
        expect(body.expectedRevision).toBe(4);
        return Response.json(
          {
            revision: 5,
            fact: {
              factId: factAcceptedId,
              factType: "SKILL",
              value: "Java",
              assertionStatus: "SUPPORTED",
              canonicalSkillId: javaSkillId,
              taxonomyVersion: "demo-1",
              provenanceKind: "EXTRACTION_ACCEPTED",
              extractionId: jobId,
              evidencePath: "/suggestions/0/evidence/0",
            },
          },
          { status: 201, headers: { ETag: '"5"' } },
        );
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

  await user.click(
    await screen.findByRole("button", { name: `Inspect Stage 2 evidence for resume ${resumeId}` }),
  );
  const inspector = await screen.findByRole("region", { name: /Evidence Inspector \(C4\)/i });

  // 1. 409 EXTRACTION_PENDING -> honest waiting state
  expect(
    await within(inspector).findByText(/Stage 2 extraction is still running on the server/i),
  ).toBeVisible();

  // 2. Refresh -> 409 INVALID_STATE -> offers Upload revised synthetic CV CTA
  await user.click(within(inspector).getByRole("button", { name: "Refresh extraction" }));
  expect(await within(inspector).findByText(/No committed Stage 2 extraction is available/i)).toBeVisible();
  await user.click(within(inspector).getByRole("button", { name: "Upload revised synthetic CV" }));
  expect(screen.getByLabelText(/Synthetic PDF or DOCX fixture/i)).toHaveFocus();

  // 3. Refresh -> 200 with malformed span filtered out
  await user.click(within(inspector).getByRole("button", { name: "Refresh extraction" }));
  expect(await within(inspector).findByText("/text [8..12)")).toBeVisible();
  expect(within(inspector).queryByText("/evil [10..5)")).not.toBeInTheDocument();
  expect(within(inspector).getByRole("button", { name: "Accept Forged Span Degree from CV" })).toBeDisabled();

  // 4. 409 REVISION_CONFLICT -> disables save -> Reload profile in place -> retry with rev 4 succeeds!
  await user.click(within(inspector).getByRole("button", { name: "Accept Java from CV" }));
  expect(await within(inspector).findByText(/Reload latest profile revision/i)).toBeVisible();
  expect(within(inspector).getByRole("button", { name: "Accept Java from CV" })).toBeDisabled();

  await user.click(within(inspector).getByRole("button", { name: "Reload profile" }));
  expect(await within(inspector).findByText(/Profile revision reloaded/i)).toBeVisible();

  await user.click(within(inspector).getByRole("button", { name: "Accept Java from CV" }));
  expect(await within(inspector).findByText(/Accepted "Java" from CV/i)).toBeVisible();
});

test("C4 avoids conflict+refresh deadlock, guards cross-resume save races, preserves evidenceIndex, and shows VALID banner even on stale row status", async () => {
  const resumeB = "77777777-7777-4777-8777-777777777777";
  const jobB = "88888888-8888-4888-8888-888888888888";
  const sqlSkillId = "00000000-0000-0000-0000-000000000006";
  let profileRev = 0;
  let profileGetCount = 0;
  let postCount = 0;
  const deferred: { resolve: ((res: Response) => void) | null } = { resolve: null };
  const reloadDeferred: { resolve: ((res: Response) => void) | null } = { resolve: null };
  const postedBodies: Record<string, unknown>[] = [];

  vi.stubGlobal(
    "fetch",
    vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = typeof input === "string" ? input : input.toString();
      const method = (init?.method ?? "GET").toUpperCase();
      if (url === "/api/v1/profile" && method === "GET") {
        profileGetCount++;
        if (profileGetCount === 2) {
          return new Promise<Response>((resolve) => {
            reloadDeferred.resolve = resolve;
          });
        }
      }
      if (url.startsWith("/api/v1/resumes?") && method === "GET") {
        return Response.json({
          items: [
            {
              resumeId,
              uploadedAt: "2026-12-03T10:00:00Z",
              byteSize: 4096,
              processingJobId: jobId,
              mediaType: "application/pdf",
              state: "COMPLETED",
              screeningStatus: "VALID",
            },
            {
              resumeId: resumeB,
              uploadedAt: "2026-12-03T11:00:00Z",
              byteSize: 4096,
              processingJobId: jobB,
              mediaType: "application/pdf",
              state: "PROCESSING",
              screeningStatus: "PENDING_SCREENING",
            },
          ],
          page: { limit: 20, hasMore: false, nextCursor: null },
        });
      }
      const base = baseCandidateRoutes(url, method, profileRev);
      if (base) return base;
      if (url === `/api/v1/resumes/${resumeId}/extraction` && method === "GET") {
        return Response.json({
          ...sampleExtraction,
          suggestions: [
            {
              ...sampleExtraction.suggestions[0],
              evidence: [
                { path: "/evil", start: 5, end: 2 },
                { path: "/text", start: 8, end: 12 },
              ],
            },
          ],
        });
      }
      if (url === `/api/v1/resumes/${resumeB}/extraction` && method === "GET") {
        return Response.json({
          ...sampleExtraction,
          extractionId: jobB,
          suggestions: [
            {
              factType: "SKILL",
              value: "SQL",
              originalTerm: "SQL",
              canonicalSkillId: sqlSkillId,
              taxonomyVersion: "demo-1",
              ambiguityStatus: "MAPPED",
              evidence: [{ path: "/text", start: 28, end: 31 }],
            },
          ],
        });
      }
      if (url === "/api/v1/profile/facts" && method === "POST") {
        postCount++;
        const body = JSON.parse(String(init?.body ?? "{}")) as Record<string, unknown>;
        postedBodies.push(body);
        if (postCount === 1) {
          profileRev = 2;
          return Response.json(
            {
              status: 409,
              errorCode: "REVISION_CONFLICT",
              message: "Stale revision.",
              correlationId: "cid-rev-2",
              timestamp: "2026-12-07T01:00:00Z",
              path: url,
              retryable: false,
            },
            { status: 409 },
          );
        }
        return new Promise<Response>((resolve) => {
          deferred.resolve = resolve;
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

  await user.click(
    await screen.findByRole("button", { name: `Inspect Stage 2 evidence for resume ${resumeId}` }),
  );
  const inspector = await screen.findByRole("region", { name: /Evidence Inspector \(C4\)/i });

  // 1. Trigger 409 REVISION_CONFLICT, verify preserved index 1 after malformed index 0, then click Refresh extraction
  await user.click(within(inspector).getByRole("button", { name: "Accept Java from CV" }));
  expect(postedBodies[0]?.evidencePath).toBe("/suggestions/0/evidence/1");
  expect(await within(inspector).findByRole("button", { name: "Reload profile" })).toBeVisible();

  await user.click(within(inspector).getByRole("button", { name: "Refresh extraction" }));
  // Reload profile button MUST stay visible after Refresh extraction (no deadlock!)
  expect(await within(inspector).findByRole("button", { name: "Reload profile" })).toBeVisible();

  // While Reload profile is in flight, Refresh extraction & Close inspector are disabled and aria-busy is true (R2-MEDIUM-2)
  await user.click(within(inspector).getByRole("button", { name: "Reload profile" }));
  expect(within(inspector).getByRole("button", { name: "Refresh extraction" })).toBeDisabled();
  expect(within(inspector).getByRole("button", { name: "Close inspector" })).toBeDisabled();
  expect(inspector).toHaveAttribute("aria-busy", "true");

  // Simulate transient reload failure -> clears loading/aria-busy cleanly so user can retry
  reloadDeferred.resolve?.(
    Response.json(
      {
        status: 503,
        errorCode: "TEMPORARILY_UNAVAILABLE",
        message: "Try again.",
        correlationId: "cid-reload-fail",
        timestamp: "2026-12-07T01:01:00Z",
        path: "/api/v1/profile",
        retryable: true,
      },
      { status: 503 },
    ),
  );
  expect(
    await within(inspector).findByText(/Could not reload your profile revision\. Try again\./i),
  ).toBeVisible();
  expect(inspector).toHaveAttribute("aria-busy", "false");
  expect(within(inspector).getByRole("button", { name: "Refresh extraction" })).toBeEnabled();

  // Retry Reload profile -> succeeds cleanly
  await user.click(within(inspector).getByRole("button", { name: "Reload profile" }));
  expect(await within(inspector).findByText(/Profile revision reloaded/i)).toBeVisible();

  // 2. Start saving on resumeA, then immediately switch inspector to resumeB before resumeA's POST resolves
  await user.click(within(inspector).getByRole("button", { name: "Accept Java from CV" }));
  await user.click(screen.getByRole("button", { name: `Inspect Stage 2 evidence for resume ${resumeB}` }));
  expect(await within(inspector).findByText("/text [28..31)")).toBeVisible();
  // Even though resumeB list row had cached PENDING_SCREENING, a 200 extraction shows VALID banner
  expect(
    within(inspector).getByText(/Stage 1 Quality Gate: VALID → Stage 2 Extraction Complete/i),
  ).toBeVisible();

  // Resolve resumeA's stale POST -> must NOT mark resumeB's SQL row as Accepted from CV
  deferred.resolve?.(
    Response.json(
      {
        revision: 3,
        fact: {
          factId: factAcceptedId,
          factType: "SKILL",
          value: "Java",
          assertionStatus: "SUPPORTED",
          canonicalSkillId: javaSkillId,
          taxonomyVersion: "demo-1",
          provenanceKind: "EXTRACTION_ACCEPTED",
          extractionId: jobId,
          evidencePath: "/suggestions/0/evidence/1",
        },
      },
      { status: 201, headers: { ETag: '"3"' } },
    ),
  );
  await Promise.resolve();
  expect(within(inspector).queryByText("Accepted from CV")).not.toBeInTheDocument();
  expect(within(inspector).queryByText(/Accepted "Java" from CV/i)).not.toBeInTheDocument();
});
