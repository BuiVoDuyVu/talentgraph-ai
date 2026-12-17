import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { afterEach, expect, it, vi } from "vitest";
import { AuthProvider } from "../auth/AuthProvider";
import { WorkspaceRoutes } from "../../routes/WorkspaceRoutes";

afterEach(() => {
  vi.unstubAllGlobals();
});

const candidateGrant = {
  actor: { accountId: "11111111-1111-4111-8111-111111111111", role: "CANDIDATE" as const },
  accessToken: "synthetic-cand-token",
  expiresAt: new Date(Date.now() + 900_000).toISOString(),
};

it("hydrates saved state, toggles unsave/save, and reuses exact Idempotency-Key across retry on /jobs/:jobId", async () => {
  const jobId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa";
  const companyId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb";
  let applyAttempt = 0;
  const fetcher = vi.fn(async (url: string, init?: RequestInit) => {
    if (url === "/api/v1/auth/sessions/refresh") return Response.json(candidateGrant);
    if (url === "/api/v1/profile" && init?.method === "GET") {
      return Response.json(
        {
          profileId: "44444444-4444-4444-8444-444444444444",
          revision: 1,
          headline: "Java Candidate",
          location: "HCMC",
          experienceBand: "ENTRY",
          syntheticFixture: false,
          discoveryOptIn: false,
          facts: [],
        },
        { headers: { ETag: '"1"' } },
      );
    }
    if (url === "/api/v1/me/dashboard")
      return Response.json({ submitted: 0, inReview: 0, offered: 0, rejected: 0 });
    if (url.startsWith("/api/v1/recommendations/jobs"))
      return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
    if (url.startsWith("/api/v1/saved-jobs") && (!init?.method || init.method === "GET")) {
      return Response.json({
        items: [
          {
            jobId,
            companyId,
            title: "Java Intern",
            description: "Build APIs",
            requirementsText: "Java 21",
            requirements: [],
            location: "HCMC",
            employmentType: "INTERN",
            experienceBand: "ENTRY",
            publishedAt: "2026-12-01T15:00:00Z",
            contentRevision: 2,
          },
        ],
        page: { limit: 20, hasMore: false, nextCursor: null },
      });
    }
    if (url.startsWith("/api/v1/me/applications")) {
      return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
    }
    if (url === `/api/v1/jobs/${jobId}`) {
      return Response.json({
        jobId,
        companyId,
        title: "Java Intern",
        description: "Build APIs",
        requirementsText: "Java 21",
        requirements: [],
        location: "HCMC",
        employmentType: "INTERN",
        experienceBand: "ENTRY",
        publishedAt: "2026-12-01T15:00:00Z",
        contentRevision: 2,
      });
    }
    if (url === `/api/v1/companies/${companyId}`) {
      return Response.json({ companyId, name: "Apply Labs", description: "Synthetic team" });
    }
    if (url === `/api/v1/saved-jobs/${jobId}`) return new Response(null, { status: 204 });
    if (url === `/api/v1/jobs/${jobId}/applications` && init?.method === "POST") {
      applyAttempt++;
      if (applyAttempt === 1) {
        return Response.json(
          {
            status: 503,
            errorCode: "TEMPORARILY_UNAVAILABLE",
            message: "Busy",
            correlationId: "cid-busy",
            timestamp: "2026-12-01T00:00:00Z",
            path: url,
            retryable: true,
          },
          { status: 503 },
        );
      }
      return Response.json(
        {
          applicationId: "dddddddd-dddd-4ddd-8ddd-dddddddddddd",
          jobId,
          stage: "SUBMITTED",
          revision: 1,
          submittedAt: "2026-12-01T15:10:00Z",
          subjectRevoked: false,
          history: [
            {
              revision: 1,
              priorStage: null,
              stage: "SUBMITTED",
              actorKind: "CANDIDATE",
              occurredAt: "2026-12-01T15:10:00Z",
            },
          ],
        },
        { status: 201 },
      );
    }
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

  // Navigate from authenticated /candidate workspace to /jobs/:jobId; saved state hydrates to Remove saved job!
  await user.click(await screen.findByRole("link", { name: "Java Intern" }));
  expect(await screen.findByText(/Apply Labs/i)).toBeVisible();
  expect(await screen.findByRole("button", { name: "Remove saved job" })).toBeVisible();

  await user.click(screen.getByRole("button", { name: "Remove saved job" }));
  expect(await screen.findByText(/Job removed/i)).toBeVisible();
  await user.click(screen.getByRole("button", { name: "Save job" }));
  expect(await screen.findByText(/Job saved/i)).toBeVisible();

  // First apply fails with 503; retry succeeds with 201 using the EXACT SAME Idempotency-Key header.
  await user.click(screen.getByRole("button", { name: "Apply to job" }));
  expect(await screen.findByRole("alert")).toHaveTextContent(/Could not submit application/i);
  await user.click(screen.getByRole("button", { name: "Apply to job" }));
  expect(await screen.findByText(/Application submitted and recorded/i)).toBeVisible();

  const applyCalls = fetcher.mock.calls.filter(
    ([u, init]) => u === `/api/v1/jobs/${jobId}/applications` && init?.method === "POST",
  );
  expect(applyCalls).toHaveLength(2);
  const key1 = (applyCalls[0]?.[1]?.headers as Headers).get("Idempotency-Key");
  const key2 = (applyCalls[1]?.[1]?.headers as Headers).get("Idempotency-Key");
  expect(key1).toBeTruthy();
  expect(key2).toBe(key1);
});

it("renders candidate dashboard counts, removes saved job, and recovers cleanly on stage filter failure without desync", async () => {
  const jobId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa";
  const appId = "dddddddd-dddd-4ddd-8ddd-dddddddddddd";
  const fetcher = vi.fn(async (url: string, init?: RequestInit) => {
    if (url === "/api/v1/auth/sessions/refresh") return Response.json(candidateGrant);
    if (url === "/api/v1/profile" && init?.method === "GET") {
      return Response.json(
        {
          profileId: "44444444-4444-4444-8444-444444444444",
          revision: 1,
          headline: "Java Candidate",
          location: "HCMC",
          experienceBand: "ENTRY",
          syntheticFixture: false,
          discoveryOptIn: false,
          facts: [],
        },
        { headers: { ETag: '"1"' } },
      );
    }
    if (url === "/api/v1/me/dashboard")
      return Response.json({ submitted: 2, inReview: 1, offered: 0, rejected: 0 });
    if (url.startsWith("/api/v1/recommendations/jobs"))
      return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
    if (url.startsWith("/api/v1/saved-jobs") && (!init?.method || init.method === "GET")) {
      return Response.json({
        items: [
          {
            jobId,
            companyId: "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
            title: "Saved Backend Role",
            description: "D",
            requirementsText: "R",
            requirements: [],
            location: "Da Nang",
            employmentType: "INTERN",
            experienceBand: "ENTRY",
            publishedAt: "2026-12-01T15:00:00Z",
            contentRevision: 1,
          },
        ],
        page: { limit: 20, hasMore: false, nextCursor: null },
      });
    }
    if (url === `/api/v1/saved-jobs/${jobId}` && init?.method === "DELETE")
      return new Response(null, { status: 204 });
    if (url.includes("stage=OFFERED")) {
      return Response.json(
        {
          status: 503,
          errorCode: "TEMPORARILY_UNAVAILABLE",
          message: "Unavailable",
          correlationId: "cid-filter-fail",
          timestamp: "2026-12-01T00:00:00Z",
          path: url,
          retryable: true,
        },
        { status: 503, headers: { "X-Correlation-Id": "cid-filter-fail" } },
      );
    }
    if (url.startsWith("/api/v1/me/applications")) {
      return Response.json({
        items: [
          {
            applicationId: appId,
            jobId,
            stage: "IN_REVIEW",
            revision: 2,
            submittedAt: "2026-12-01T15:10:00Z",
            subjectRevoked: false,
            history: [
              {
                revision: 1,
                priorStage: null,
                stage: "SUBMITTED",
                actorKind: "CANDIDATE",
                occurredAt: "2026-12-01T15:10:00Z",
              },
              {
                revision: 2,
                priorStage: "SUBMITTED",
                stage: "IN_REVIEW",
                actorKind: "RECRUITER",
                occurredAt: "2026-12-01T15:20:00Z",
              },
            ],
          },
        ],
        page: { limit: 20, hasMore: false, nextCursor: null },
      });
    }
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

  expect(await screen.findByText("Saved Backend Role")).toBeVisible();
  expect(screen.getByText("Stage history (2)")).toBeVisible();
  expect(screen.getByText("2")).toBeVisible();

  await user.click(screen.getByRole("button", { name: "Remove saved Saved Backend Role" }));
  await waitFor(() => expect(screen.queryByText("Saved Backend Role")).toBeNull());

  const stageSelect = screen.getByLabelText("Stage") as HTMLSelectElement;
  await user.selectOptions(stageSelect, "IN_REVIEW");
  await waitFor(() =>
    expect(fetcher.mock.calls.some(([u]) => String(u).includes("stage=IN_REVIEW"))).toBe(true),
  );
  expect(stageSelect.value).toBe("IN_REVIEW");

  // Failing stage filter reverts select back to IN_REVIEW, shows error banner, and forwards correlationId.
  await user.selectOptions(stageSelect, "OFFERED");
  expect(await screen.findByText(/Could not load applications/i)).toBeVisible();
  expect(stageSelect.value).toBe("IN_REVIEW");
  expect(screen.getByText("cid-filter-fail")).toBeInTheDocument();
});

it("disables Apply on 409 REVISION_CONFLICT until reload and mints a fresh Idempotency-Key for the new revision", async () => {
  const jobId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa";
  const companyId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb";
  let jobLoads = 0;
  const fetcher = vi.fn(async (url: string, init?: RequestInit) => {
    if (url === "/api/v1/auth/sessions/refresh") return Response.json(candidateGrant);
    if (url === "/api/v1/profile" && init?.method === "GET") {
      return Response.json(
        {
          profileId: "44444444-4444-4444-8444-444444444444",
          revision: 1,
          headline: "Java Candidate",
          location: "HCMC",
          experienceBand: "ENTRY",
          syntheticFixture: false,
          discoveryOptIn: false,
          facts: [],
        },
        { headers: { ETag: '"1"' } },
      );
    }
    if (url === "/api/v1/me/dashboard")
      return Response.json({ submitted: 0, inReview: 0, offered: 0, rejected: 0 });
    if (url.startsWith("/api/v1/saved-jobs")) {
      return Response.json({
        items: [
          {
            jobId,
            companyId,
            title: "Revision Test Role",
            description: "D",
            requirementsText: "R",
            requirements: [],
            location: "HCMC",
            employmentType: "INTERN",
            experienceBand: "ENTRY",
            publishedAt: "2026-12-01T15:00:00Z",
            contentRevision: 1,
          },
        ],
        page: { limit: 20, hasMore: false, nextCursor: null },
      });
    }
    if (url.startsWith("/api/v1/me/applications"))
      return Response.json({ items: [], page: { limit: 100, hasMore: false, nextCursor: null } });
    if (url === `/api/v1/jobs/${jobId}`) {
      jobLoads++;
      return Response.json({
        jobId,
        companyId,
        title: "Revision Test Role",
        description: "D",
        requirementsText: "R",
        requirements: [],
        location: "HCMC",
        employmentType: "INTERN",
        experienceBand: "ENTRY",
        publishedAt: "2026-12-01T15:00:00Z",
        contentRevision: jobLoads === 1 ? 1 : 2,
      });
    }
    if (url === `/api/v1/companies/${companyId}`) {
      return Response.json({ companyId, name: "Rev Labs", description: "Synthetic" });
    }
    if (url === `/api/v1/jobs/${jobId}/applications` && init?.method === "POST") {
      const body = JSON.parse(String(init.body));
      if (body.contentRevision === 1) {
        return Response.json(
          {
            status: 409,
            errorCode: "REVISION_CONFLICT",
            message: "Stale revision",
            correlationId: "cid-rev",
            timestamp: "2026-12-01T00:00:00Z",
            path: url,
            retryable: false,
          },
          { status: 409 },
        );
      }
      return Response.json(
        {
          applicationId: "eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee",
          jobId,
          stage: "SUBMITTED",
          revision: 1,
          submittedAt: "2026-12-01T15:10:00Z",
          subjectRevoked: false,
          history: [
            {
              revision: 1,
              priorStage: null,
              stage: "SUBMITTED",
              actorKind: "CANDIDATE",
              occurredAt: "2026-12-01T15:10:00Z",
            },
          ],
        },
        { status: 201 },
      );
    }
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

  await user.click(await screen.findByRole("link", { name: "Revision Test Role" }));
  expect(await screen.findByText(/Rev Labs/i)).toBeVisible();
  await user.click(screen.getByRole("button", { name: "Apply to job" }));
  expect(await screen.findByText(/listing was updated/i)).toBeVisible();
  expect(screen.getByRole("button", { name: "Apply to job" })).toBeDisabled();

  await user.click(screen.getByRole("button", { name: "Reload job" }));
  await waitFor(() => expect(screen.queryByText(/listing was updated/i)).toBeNull());
  expect(screen.getByRole("button", { name: "Apply to job" })).toBeEnabled();

  await user.click(screen.getByRole("button", { name: "Apply to job" }));
  expect(await screen.findByText(/Application submitted and recorded/i)).toBeVisible();

  const applyCalls = fetcher.mock.calls.filter(
    ([u, init]) => u === `/api/v1/jobs/${jobId}/applications` && init?.method === "POST",
  );
  expect(applyCalls).toHaveLength(2);
  const key1 = (applyCalls[0]?.[1]?.headers as Headers).get("Idempotency-Key");
  const key2 = (applyCalls[1]?.[1]?.headers as Headers).get("Idempotency-Key");
  expect(key1).toBeTruthy();
  expect(key2).toBeTruthy();
  expect(key2).not.toBe(key1);
});

it("shows workspace link on 409 INTENT_CONFLICT/INVALID_STATE and resets saved/applied state across job navigation", async () => {
  const jobA = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaa1";
  const jobB = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaa2";
  const companyId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb";
  const fetcher = vi.fn(async (url: string, init?: RequestInit) => {
    if (url === "/api/v1/auth/sessions/refresh") return Response.json(candidateGrant);
    if (url === "/api/v1/profile" && init?.method === "GET") {
      return Response.json(
        {
          profileId: "44444444-4444-4444-8444-444444444444",
          revision: 1,
          headline: "Java Candidate",
          location: "HCMC",
          experienceBand: "ENTRY",
          syntheticFixture: false,
          discoveryOptIn: false,
          facts: [],
        },
        { headers: { ETag: '"1"' } },
      );
    }
    if (url === "/api/v1/me/dashboard")
      return Response.json({ submitted: 1, inReview: 0, offered: 0, rejected: 0 });
    if (url.startsWith("/api/v1/jobs?") || url === "/api/v1/jobs") {
      return Response.json({
        items: [
          {
            jobId: jobA,
            companyId,
            title: "Job Alpha",
            description: "A",
            requirementsText: "R",
            requirements: [],
            location: "HCMC",
            employmentType: "INTERN",
            experienceBand: "ENTRY",
            publishedAt: "2026-12-01T15:00:00Z",
            contentRevision: 1,
          },
          {
            jobId: jobB,
            companyId,
            title: "Job Beta",
            description: "B",
            requirementsText: "R",
            requirements: [],
            location: "HCMC",
            employmentType: "INTERN",
            experienceBand: "ENTRY",
            publishedAt: "2026-12-01T15:00:00Z",
            contentRevision: 1,
          },
        ],
        page: { limit: 20, hasMore: false, nextCursor: null },
      });
    }
    if (url.startsWith("/api/v1/saved-jobs") && (!init?.method || init.method === "GET")) {
      return Response.json({
        items: [
          {
            jobId: jobA,
            companyId,
            title: "Job Alpha",
            description: "A",
            requirementsText: "R",
            requirements: [],
            location: "HCMC",
            employmentType: "INTERN",
            experienceBand: "ENTRY",
            publishedAt: "2026-12-01T15:00:00Z",
            contentRevision: 1,
          },
        ],
        page: { limit: 100, hasMore: false, nextCursor: null },
      });
    }
    if (url.startsWith("/api/v1/me/applications")) {
      return Response.json({
        items: [
          {
            applicationId: "ffffffff-ffff-4fff-8fff-ffffffffffff",
            jobId: jobA,
            stage: "SUBMITTED",
            revision: 1,
            submittedAt: "2026-12-01T15:10:00Z",
            subjectRevoked: false,
            history: [],
          },
        ],
        page: { limit: 100, hasMore: false, nextCursor: null },
      });
    }
    if (url === `/api/v1/jobs/${jobA}`) {
      return Response.json({
        jobId: jobA,
        companyId,
        title: "Job Alpha",
        description: "A",
        requirementsText: "R",
        requirements: [],
        location: "HCMC",
        employmentType: "INTERN",
        experienceBand: "ENTRY",
        publishedAt: "2026-12-01T15:00:00Z",
        contentRevision: 1,
      });
    }
    if (url === `/api/v1/jobs/${jobB}`) {
      return Response.json({
        jobId: jobB,
        companyId,
        title: "Job Beta",
        description: "B",
        requirementsText: "R",
        requirements: [],
        location: "HCMC",
        employmentType: "INTERN",
        experienceBand: "ENTRY",
        publishedAt: "2026-12-01T15:00:00Z",
        contentRevision: 1,
      });
    }
    if (url === `/api/v1/companies/${companyId}`)
      return Response.json({ companyId, name: "Nav Co", description: "Synthetic" });
    if (url === `/api/v1/jobs/${jobB}/applications` && init?.method === "POST") {
      return Response.json(
        {
          status: 409,
          errorCode: "INTENT_CONFLICT",
          message: "Conflict",
          correlationId: "cid-intent",
          timestamp: "2026-12-01T00:00:00Z",
          path: url,
          retryable: false,
        },
        { status: 409 },
      );
    }
    if (url === `/api/v1/saved-jobs/${jobB}` && init?.method === "PUT") {
      return Response.json(
        {
          status: 409,
          errorCode: "INVALID_STATE",
          message: "No profile",
          correlationId: "cid-noprof",
          timestamp: "2026-12-01T00:00:00Z",
          path: url,
          retryable: false,
        },
        { status: 409 },
      );
    }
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

  // Navigate to Job A -> hydrates as already applied & saved.
  await user.click(await screen.findByRole("link", { name: "Job Alpha" }));
  expect(await screen.findByText(/Nav Co/i)).toBeVisible();
  expect(await screen.findByRole("button", { name: "Application submitted" })).toBeDisabled();
  expect(screen.getByRole("button", { name: "Remove saved job" })).toBeVisible();

  // Navigate back to directory and into Job B -> saved & applied reset cleanly!
  await user.click(screen.getByRole("link", { name: "Back to job directory" }));
  await user.click(await screen.findByRole("link", { name: "Job Beta" }));
  expect(await screen.findByText("Job Beta")).toBeVisible();
  expect(screen.getByRole("button", { name: "Apply to job" })).toBeEnabled();
  expect(screen.getByRole("button", { name: "Save job" })).toBeVisible();

  // 409 INTENT_CONFLICT shows Go to candidate workspace link.
  await user.click(screen.getByRole("button", { name: "Apply to job" }));
  expect(await screen.findByText(/different intent/i)).toBeVisible();
  expect(screen.getByRole("link", { name: "Go to candidate workspace" })).toBeVisible();

  // 409 INVALID_STATE on save also shows Go to candidate workspace link.
  await user.click(screen.getByRole("button", { name: "Save job" }));
  expect(await screen.findByText(/Create your synthetic candidate profile/i)).toBeVisible();
  expect(screen.getByRole("link", { name: "Go to candidate workspace" })).toBeVisible();
});

it("preserves loaded job card and hydrates saved/applied state when actor arrives asynchronously after load", async () => {
  const jobId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaa9";
  const companyId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb";
  const fetcher = vi.fn(async (url: string) => {
    if (url === `/api/v1/jobs/${jobId}`) {
      return Response.json({
        jobId,
        companyId,
        title: "Cross-Tab Role",
        description: "Async actor test",
        requirementsText: "Java 21",
        requirements: [],
        location: "HCMC",
        employmentType: "INTERN",
        experienceBand: "ENTRY",
        publishedAt: "2026-12-01T15:00:00Z",
        contentRevision: 1,
      });
    }
    if (url === `/api/v1/companies/${companyId}`) {
      return Response.json({ companyId, name: "Tab Sync Co", description: "Synthetic" });
    }
    if (url.startsWith("/api/v1/saved-jobs")) {
      return Response.json({
        items: [
          {
            jobId,
            companyId,
            title: "Cross-Tab Role",
            description: "Async actor test",
            requirementsText: "Java 21",
            requirements: [],
            location: "HCMC",
            employmentType: "INTERN",
            experienceBand: "ENTRY",
            publishedAt: "2026-12-01T15:00:00Z",
            contentRevision: 1,
          },
        ],
        page: { limit: 100, hasMore: false, nextCursor: null },
      });
    }
    if (url.startsWith("/api/v1/me/applications")) {
      return Response.json({
        items: [
          {
            applicationId: "99999999-9999-4999-8999-999999999999",
            jobId,
            stage: "IN_REVIEW",
            revision: 2,
            submittedAt: "2026-12-01T15:10:00Z",
            subjectRevoked: false,
            history: [],
          },
        ],
        page: { limit: 100, hasMore: false, nextCursor: null },
      });
    }
    throw new Error("Unexpected fetch: " + url);
  });
  vi.stubGlobal("fetch", fetcher);

  render(
    <MemoryRouter initialEntries={[`/jobs/${jobId}`]}>
      <AuthProvider>
        <WorkspaceRoutes />
      </AuthProvider>
    </MemoryRouter>,
  );

  // Job renders anonymously first without candidate action controls.
  expect(await screen.findByText("Cross-Tab Role")).toBeVisible();
  expect(screen.queryByRole("button", { name: "Apply to job" })).toBeNull();

  // Simulate cross-tab candidate sign-in arriving after load() finished.
  const peer = new BroadcastChannel("tg-identity");
  try {
    peer.postMessage(candidateGrant);
    expect(await screen.findByRole("button", { name: "Application submitted" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Remove saved job" })).toBeVisible();
    expect(screen.getByText("Cross-Tab Role")).toBeVisible();

    // Simulate cross-tab sign-out: job card remains visible while candidate actions disappear.
    peer.postMessage(null);
    await waitFor(() => expect(screen.queryByRole("button", { name: "Remove saved job" })).toBeNull());
    expect(screen.getByText("Cross-Tab Role")).toBeVisible();
  } finally {
    peer.close();
  }
});
