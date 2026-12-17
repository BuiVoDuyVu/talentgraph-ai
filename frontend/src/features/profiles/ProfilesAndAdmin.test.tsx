import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { afterEach, expect, it, vi } from "vitest";
import { AuthProvider } from "../auth/AuthProvider";
import { WorkspaceRoutes } from "../../routes/WorkspaceRoutes";

afterEach(() => {
  vi.unstubAllGlobals();
});

const makeGrant = (role: "CANDIDATE" | "RECRUITER" | "ADMIN") => ({
  actor: { accountId: "11111111-1111-4111-8111-111111111111", role },
  accessToken: "synthetic-bearer-token",
  expiresAt: new Date(Date.now() + 900_000).toISOString(),
});

it("creates a private profile, blocks unverified opt-in, converts D2 provenance and forwards server ETag across sequential deletes", async () => {
  const extractedFact = {
    factId: "22222222-2222-4222-8222-222222222222",
    factType: "PROJECT",
    value: "Synthetic Search Pipeline",
    assertionStatus: "SUPPORTED",
    canonicalSkillId: null,
    taxonomyVersion: null,
    provenanceKind: "EXTRACTION_ACCEPTED",
    extractionId: "33333333-3333-4333-8333-333333333333",
    evidencePath: "/suggestions/0/evidence/0",
  };
  const secondFact = {
    factId: "77777777-7777-4777-8777-777777777777",
    factType: "LANGUAGE",
    value: "Vietnamese",
    assertionStatus: "SUPPORTED",
    canonicalSkillId: null,
    taxonomyVersion: null,
    provenanceKind: "OWNER_AUTHORED",
    extractionId: null,
    evidencePath: null,
  };
  const initialProfile = {
    profileId: "44444444-4444-4444-8444-444444444444",
    revision: 0,
    headline: "Synthetic Java Intern",
    location: "Ho Chi Minh City",
    experienceBand: "ENTRY",
    syntheticFixture: false,
    discoveryOptIn: false,
    facts: [extractedFact, secondFact],
  };
  const fetcher = vi.fn(async (url: string, init?: RequestInit) => {
    if (url === "/api/v1/auth/sessions/refresh") return Response.json(makeGrant("CANDIDATE"));
    if (url === "/api/v1/profile" && init?.method === "GET") {
      return Response.json(
        {
          status: 409,
          errorCode: "INVALID_STATE",
          message: "Conflict",
          correlationId: "cid-1",
          timestamp: "2026-12-01T00:00:00Z",
          path: "/api/v1/profile",
          retryable: false,
        },
        { status: 409 },
      );
    }
    if (url === "/api/v1/profile" && init?.method === "POST") {
      return Response.json(initialProfile, { status: 201, headers: { ETag: '"0"' } });
    }
    if (url === "/api/v1/profile" && init?.method === "PATCH") {
      return Response.json(
        {
          status: 422,
          errorCode: "INVALID_VALUE",
          message: "Unprocessable Entity",
          correlationId: "cid-2",
          timestamp: "2026-12-01T00:00:00Z",
          path: "/api/v1/profile",
          retryable: false,
          fieldErrors: [{ field: "discoveryOptIn", code: "INVALID_VALUE" }],
        },
        { status: 422 },
      );
    }
    if (url === `/api/v1/profile/facts/${extractedFact.factId}` && init?.method === "PUT") {
      return Response.json(
        {
          revision: 1,
          fact: {
            ...extractedFact,
            provenanceKind: "OWNER_AUTHORED",
            extractionId: null,
            evidencePath: null,
          },
        },
        { headers: { ETag: '"1"' } },
      );
    }
    if (url === `/api/v1/profile/facts/${extractedFact.factId}` && init?.method === "DELETE") {
      // Server returns ETag "7" (non-sequential) to prove the client forwards the real server ETag header (H-3).
      return new Response(null, { status: 204, headers: { ETag: '"7"' } });
    }
    if (url === `/api/v1/profile/facts/${secondFact.factId}` && init?.method === "DELETE") {
      return new Response(null, { status: 204, headers: { ETag: '"8"' } });
    }
    if (url === "/api/v1/me/dashboard")
      return Response.json({ submitted: 0, inReview: 0, offered: 0, rejected: 0 });
    if (url.startsWith("/api/v1/recommendations/jobs"))
      return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
    if (url.startsWith("/api/v1/saved-jobs"))
      return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
    if (url.startsWith("/api/v1/me/applications"))
      return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
    if (url.startsWith("/api/v1/resumes"))
      return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
    if (url.startsWith("/api/v1/cleanups"))
      return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
    throw new Error("Unexpected fetch: " + url + " " + init?.method);
  });
  vi.stubGlobal("fetch", fetcher);

  render(
    <MemoryRouter initialEntries={["/candidate"]}>
      <AuthProvider>
        <WorkspaceRoutes />
      </AuthProvider>
    </MemoryRouter>,
  );
  const user = userEvent.setup();

  await user.type(await screen.findByLabelText("Headline"), "Synthetic Java Intern");
  await user.click(screen.getByRole("button", { name: "Create private profile" }));
  expect(await screen.findByText(/Private synthetic profile created/i)).toBeVisible();
  expect(screen.getByText("Accepted extraction")).toBeVisible();

  await user.click(screen.getByRole("button", { name: "Request discovery opt-in" }));
  expect(await screen.findByRole("alert")).toHaveTextContent(/server-verified synthetic fixture/i);

  await user.click(screen.getByRole("button", { name: "Keep independently" }));
  expect(await screen.findByText(/Assertion saved independently/i)).toBeVisible();

  await user.click(screen.getByRole("button", { name: "Remove Synthetic Search Pipeline" }));
  await waitFor(() => expect(screen.queryByText(/Synthetic Search Pipeline/i)).toBeNull());
  await user.click(screen.getByRole("button", { name: "Remove Vietnamese" }));
  await waitFor(() => expect(screen.queryByText(/Vietnamese/i)).toBeNull());

  const deleteCalls = fetcher.mock.calls.filter(
    ([url, init]) => url.includes("/facts/") && init?.method === "DELETE",
  );
  expect(deleteCalls).toHaveLength(2);
  expect((deleteCalls[0]?.[1]?.headers as Headers).get("If-Match")).toBe('"1"');
  expect((deleteCalls[1]?.[1]?.headers as Headers).get("If-Match")).toBe('"7"');
});

it("renders retry recovery and correlationId drawer on profile load failure and handles 409 conflict reload", async () => {
  let failFirst = true;
  const fetcher = vi.fn(async (url: string, init?: RequestInit) => {
    if (url === "/api/v1/auth/sessions/refresh") return Response.json(makeGrant("CANDIDATE"));
    if (url === "/api/v1/profile" && init?.method === "GET") {
      if (failFirst) {
        failFirst = false;
        return Response.json(
          {
            status: 503,
            errorCode: "TEMPORARILY_UNAVAILABLE",
            message: "Unavailable",
            correlationId: "cid-load-fail",
            timestamp: "2026-12-01T00:00:00Z",
            path: "/api/v1/profile",
            retryable: true,
          },
          { status: 503, headers: { "X-Correlation-Id": "cid-load-fail" } },
        );
      }
      return Response.json(
        {
          profileId: "44444444-4444-4444-8444-444444444444",
          revision: 2,
          headline: "Reloaded Headline",
          location: null,
          experienceBand: "MID",
          syntheticFixture: false,
          discoveryOptIn: false,
          facts: [],
        },
        { headers: { ETag: '"2"' } },
      );
    }
    if (url === "/api/v1/profile" && init?.method === "PATCH") {
      return Response.json(
        {
          status: 409,
          errorCode: "REVISION_CONFLICT",
          message: "Conflict",
          correlationId: "cid-409",
          timestamp: "2026-12-01T00:00:00Z",
          path: "/api/v1/profile",
          retryable: false,
        },
        { status: 409 },
      );
    }
    if (url === "/api/v1/me/dashboard")
      return Response.json({ submitted: 0, inReview: 0, offered: 0, rejected: 0 });
    if (url.startsWith("/api/v1/recommendations/jobs"))
      return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
    if (url.startsWith("/api/v1/saved-jobs"))
      return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
    if (url.startsWith("/api/v1/me/applications"))
      return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
    if (url.startsWith("/api/v1/resumes"))
      return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
    if (url.startsWith("/api/v1/cleanups"))
      return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
    throw new Error("Unexpected fetch: " + url);
  });
  vi.stubGlobal("fetch", fetcher);

  render(
    <MemoryRouter initialEntries={["/candidate"]}>
      <AuthProvider>
        <WorkspaceRoutes />
      </AuthProvider>
    </MemoryRouter>,
  );
  const user = userEvent.setup();

  expect(await screen.findByText("Profile unavailable")).toBeVisible();
  expect(screen.getByText("cid-load-fail")).toBeInTheDocument();

  await user.click(screen.getByRole("button", { name: "Retry" }));
  expect(await screen.findByDisplayValue("Reloaded Headline")).toBeVisible();

  await user.click(screen.getByRole("button", { name: "Save profile" }));
  expect(await screen.findByRole("button", { name: "Reload latest profile" })).toBeVisible();
});

it("moderates accounts, paginates accounts, and filters redacted audit events in Admin workspace", async () => {
  let enabled = true;
  let epoch = 0;
  const targetId = "55555555-5555-4555-8555-555555555555";
  const fetcher = vi.fn(async (url: string, init?: RequestInit) => {
    if (url === "/api/v1/auth/sessions/refresh") return Response.json(makeGrant("ADMIN"));
    if (url.startsWith("/api/v1/admin/moderation/accounts")) {
      return Response.json({
        items: [{ accountId: targetId, role: "CANDIDATE", enabled, sessionEpoch: epoch }],
        page: {
          limit: 20,
          hasMore: !url.includes("cursor="),
          nextCursor: url.includes("cursor=") ? null : "cur-acct-2",
        },
      });
    }
    if (url.startsWith("/api/v1/admin/moderation/companies")) {
      return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
    }
    if (url.startsWith("/api/v1/admin/moderation/jobs")) {
      return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
    }
    if (url === "/api/v1/admin/screening/summary") {
      return Response.json({
        countsByStatus: {
          PENDING_SCREENING: 0,
          VALID: 0,
          INVALID_FILE: 0,
          QUARANTINED: 0,
          DUPLICATE: 0,
          SUSPECTED_SPAM: 0,
          NEEDS_REVIEW: 0,
          PROCESSING_FAILED: 0,
        },
        pendingHumanReviewCount: 0,
        stage1BlockedOrReusedCount: 0,
        stage2EligibleCount: 0,
        medianProcessingDurationMs: null,
      });
    }
    if (url.startsWith("/api/v1/admin/screening/review-queue")) {
      return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
    }
    if (url.startsWith("/api/v1/admin/audit-events")) {
      return Response.json({
        items: enabled
          ? []
          : [
              {
                auditId: "66666666-6666-4666-8666-666666666666",
                action: "ACCOUNT_DISABLED",
                targetKind: "ACCOUNT",
                targetToken: "account_abcdef123456",
                correlationId: "cid-3",
                reasonCode: "POLICY_VIOLATION",
                occurredAt: "2026-12-01T14:00:00Z",
              },
            ],
        page: { limit: 20, hasMore: false, nextCursor: null },
      });
    }
    if (url === `/api/v1/admin/accounts/${targetId}` && init?.method === "PATCH") {
      enabled = false;
      epoch = 1;
      return Response.json({
        accountId: targetId,
        role: "CANDIDATE",
        enabled,
        sessionEpoch: epoch,
        auditId: "66666666-6666-4666-8666-666666666666",
      });
    }
    throw new Error("Unexpected fetch: " + url);
  });
  vi.stubGlobal("fetch", fetcher);

  render(
    <MemoryRouter initialEntries={["/admin"]}>
      <AuthProvider>
        <WorkspaceRoutes />
      </AuthProvider>
    </MemoryRouter>,
  );
  const user = userEvent.setup();

  await user.click(await screen.findByRole("button", { name: "Disable account 55555555" }));
  expect(await screen.findByText(/Account updated \(disabled\) and audited/i)).toBeVisible();
  expect(await screen.findByText("ACCOUNT_DISABLED")).toBeVisible();
  expect(screen.getByText("ACCOUNT:account_abcdef123456")).toBeVisible();
  expect(screen.getByText("auditId")).toBeInTheDocument();

  await user.click(screen.getByRole("button", { name: "Next accounts page" }));
  await waitFor(() =>
    expect(fetcher.mock.calls.some(([u]) => String(u).includes("cursor=cur-acct-2"))).toBe(true),
  );

  await user.type(screen.getByLabelText("Action"), "ACCOUNT_DISABLED");
  await user.click(screen.getByRole("button", { name: "Apply filters" }));
  await waitFor(() =>
    expect(fetcher.mock.calls.some(([u]) => String(u).includes("action=ACCOUNT_DISABLED"))).toBe(true),
  );
});

it("displays authenticated recruiter identity context on /recruiter", async () => {
  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string) => {
      if (url === "/api/v1/auth/sessions/refresh") return Response.json(makeGrant("RECRUITER"));
      if (url.startsWith("/api/v1/me/companies")) {
        return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
      }
      throw new Error("Unexpected fetch: " + url);
    }),
  );
  render(
    <MemoryRouter initialEntries={["/recruiter"]}>
      <AuthProvider>
        <WorkspaceRoutes />
      </AuthProvider>
    </MemoryRouter>,
  );
  expect(await screen.findByText("Authenticated recruiter context")).toBeVisible();
  expect(screen.getByText("11111111-1111-4111-8111-111111111111")).toBeVisible();
});
