import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { afterEach, expect, it, vi } from "vitest";
import { DashboardKpiGrid } from "../../components/ui/DashboardKpiGrid";
import { AppShell } from "../../layout/AppShell";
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

const recruiterGrant = {
  actor: { accountId: "22222222-2222-4222-8222-222222222222", role: "RECRUITER" as const },
  accessToken: "synthetic-rec-token",
  expiresAt: new Date(Date.now() + 900_000).toISOString(),
};

const adminGrant = {
  actor: { accountId: "33333333-3333-4333-8333-333333333333", role: "ADMIN" as const },
  accessToken: "synthetic-adm-token",
  expiresAt: new Date(Date.now() + 900_000).toISOString(),
};

it('renders DashboardKpiGrid loading skeleton with role="status" and zero duplicate region landmarks (H-2)', () => {
  render(<DashboardKpiGrid counts={null} loading={true} emptyText="Empty" />);
  expect(screen.getByRole("status", { name: "Loading dashboard counts" })).toHaveAttribute(
    "aria-busy",
    "true",
  );
  expect(screen.queryAllByRole("region")).toHaveLength(0);
});

it("prompts guests to sign in on PublicJobDetail, shows non-candidate notice for Recruiter, and adapts AppShell mobile nav by role", async () => {
  const jobId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa";
  const companyId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb";
  vi.stubGlobal("matchMedia", () => ({
    matches: false,
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
  }));
  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string) => {
      if (url === "/api/v1/health") return Response.json({ status: "UP" });
      if (url === `/api/v1/jobs/${jobId}`) {
        return Response.json({
          jobId,
          companyId,
          title: "Guest Preview Role",
          description: "Desc",
          requirementsText: "Req",
          requirements: [],
          location: "HCMC",
          employmentType: "INTERN",
          experienceBand: "ENTRY",
          publishedAt: "2026-12-02T01:00:00Z",
          contentRevision: 1,
        });
      }
      if (url === `/api/v1/companies/${companyId}`) {
        return Response.json({ companyId, name: "Demo Labs", description: "Synthetic org" });
      }
      throw new Error("Unexpected fetch: " + url);
    }),
  );

  render(
    <MemoryRouter initialEntries={[`/jobs/${jobId}`]}>
      <AppShell />
    </MemoryRouter>,
  );

  expect(await screen.findByText("Guest Preview Role")).toBeVisible();
  expect(screen.getByRole("link", { name: "Sign in to apply" })).toHaveAttribute("href", "/auth");
  const quickNav = screen.getByRole("navigation", { name: "Quick navigation" });
  expect(quickNav).toBeInTheDocument();
  expect(quickNav.querySelectorAll("a")).toHaveLength(2);

  // BroadcastChannel Recruiter sign-in updates mobile nav to include /recruiter and shows non-candidate notice on PublicJobDetail.
  const peer = new BroadcastChannel("tg-identity");
  try {
    peer.postMessage(recruiterGrant);
    expect(await screen.findByText(/Signed in as RECRUITER/i)).toBeVisible();
    expect(quickNav.querySelector('a[href="/recruiter"]')).not.toBeNull();

    peer.postMessage(adminGrant);
    await waitFor(() => expect(quickNav.querySelector('a[href="/admin"]')).not.toBeNull());

    peer.postMessage(candidateGrant);
    await waitFor(() => expect(quickNav.querySelector('a[href="/candidate"]')).not.toBeNull());
  } finally {
    peer.close();
  }
});

it("handles Candidate C1 KPI summary, focus movement/restoration on inspect, spinner isolation, empty browse link, and correlationId", async () => {
  const jobId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa";
  const app1 = "dddddddd-dddd-4ddd-8ddd-ddddddddddd1";
  const app2 = "dddddddd-dddd-4ddd-8ddd-ddddddddddd2";
  let resolveSlowDetail!: (res: Response) => void;
  let emptyMode = false;

  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string, init?: RequestInit) => {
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
        return Response.json({ submitted: 1, inReview: 2, offered: 1, rejected: 0 });
      if (url.startsWith("/api/v1/recommendations/jobs"))
        return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
      if (url.startsWith("/api/v1/saved-jobs"))
        return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
      if (url === `/api/v1/me/applications/${app1}`) {
        return new Promise<Response>((resolve) => {
          resolveSlowDetail = resolve;
        });
      }
      if (url === `/api/v1/me/applications/${app2}`) {
        return Response.json(
          {
            status: 404,
            errorCode: "NOT_FOUND",
            message: "Missing",
            correlationId: "cid-cand-404",
            timestamp: "2026-12-02T00:00:00Z",
            path: url,
            retryable: false,
          },
          { status: 404, headers: { "X-Correlation-Id": "cid-cand-404" } },
        );
      }
      if (url.startsWith("/api/v1/me/applications")) {
        if (emptyMode || url.includes("stage=REJECTED")) {
          return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
        }
        return Response.json({
          items: [
            {
              applicationId: app1,
              jobId,
              stage: "OFFERED",
              revision: 3,
              submittedAt: "2026-12-02T01:00:00Z",
              subjectRevoked: false,
              history: [],
            },
            {
              applicationId: app2,
              jobId,
              stage: "SUBMITTED",
              revision: 1,
              submittedAt: "2026-12-02T00:30:00Z",
              subjectRevoked: false,
              history: [],
            },
          ],
          page: { limit: 20, hasMore: false, nextCursor: null },
        });
      }
      throw new Error("Unexpected fetch: " + url);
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

  expect(await screen.findByText(/Total tracked applications:/i)).toHaveTextContent(
    "Total tracked applications: 4",
  );
  expect(screen.getByRole("navigation", { name: "Candidate workspace sections" })).toBeVisible();

  // Inspect app1: only app1 button has aria-busy="true", app2 button and stage filter are disabled (H-3).
  const btn1 = screen.getByRole("button", { name: `Inspect application ${app1}` });
  const btn2 = screen.getByRole("button", { name: `Inspect application ${app2}` });
  await user.click(btn1);
  await waitFor(() => expect(btn1).toHaveAttribute("aria-busy", "true"));
  expect(btn2).toBeDisabled();
  expect(btn2).toHaveAttribute("aria-busy", "false");
  expect(screen.getByLabelText("Stage")).toBeDisabled();

  resolveSlowDetail(
    Response.json(
      {
        applicationId: app1,
        jobId,
        stage: "OFFERED",
        revision: 3,
        submittedAt: "2026-12-02T01:00:00Z",
        subjectRevoked: false,
        history: [
          {
            revision: 1,
            priorStage: null,
            stage: "SUBMITTED",
            actorKind: "CANDIDATE",
            occurredAt: "2026-12-02T01:00:00Z",
          },
          {
            revision: 2,
            priorStage: "SUBMITTED",
            stage: "IN_REVIEW",
            actorKind: "RECRUITER",
            occurredAt: "2026-12-02T01:10:00Z",
          },
          {
            revision: 3,
            priorStage: "IN_REVIEW",
            stage: "OFFERED",
            actorKind: "RECRUITER",
            occurredAt: "2026-12-02T01:20:00Z",
          },
        ],
      },
      { headers: { "X-Correlation-Id": "cid-cand-detail" } },
    ),
  );

  // Detail panel opens as semantic <section> and receives keyboard focus; Close details restores focus (H-5, M-4)!
  const detailRegion = await screen.findByRole("region", { name: "Application detail" });
  expect(detailRegion).toHaveFocus();
  expect(screen.getByText(/IN_REVIEW → OFFERED/i)).toBeVisible();
  expect(screen.getByText("cid-cand-detail")).toBeInTheDocument();

  await user.click(screen.getByRole("button", { name: "Close details" }));
  await waitFor(() => expect(screen.queryByRole("region", { name: "Application detail" })).toBeNull());
  expect(btn1).toHaveFocus();

  // 404 inspect recovery + correlationId propagation.
  await user.click(btn2);
  expect(await screen.findByText(/no longer available/i)).toBeVisible();
  expect(screen.getByText("cid-cand-404")).toBeInTheDocument();

  // Empty stage view renders actionable Browse published jobs link (and clears detailError).
  emptyMode = true;
  await user.selectOptions(screen.getByLabelText("Stage"), "REJECTED");
  expect(await screen.findByText(/No applications in this view yet/i)).toBeVisible();
  expect(screen.queryByText(/no longer available/i)).toBeNull();
});

it("handles Recruiter R1/R4 KPI summary, frozen D1 inspect, Close cancellation, and clearing selectedApp on moveStage 409 (H-4, M-3)", async () => {
  const companyId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb";
  const jobId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa";
  const appLive = "dddddddd-dddd-4ddd-8ddd-ddddddddddd2";
  const appFrozen = "dddddddd-dddd-4ddd-8ddd-ddddddddddd3";
  let resolveSlowLive!: (res: Response) => void;

  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string, init?: RequestInit) => {
      if (url === "/api/v1/auth/sessions/refresh") return Response.json(recruiterGrant);
      if (url.startsWith("/api/v1/me/companies")) {
        return Response.json({
          items: [{ companyId, name: "Dashboard Labs", description: "Synthetic", revision: 0 }],
          page: { limit: 20, hasMore: false, nextCursor: null },
        });
      }
      if (url.startsWith(`/api/v1/companies/${companyId}/jobs`)) {
        return Response.json({
          items: [
            {
              jobId,
              companyId,
              title: "Platform Intern",
              description: "D",
              requirementsText: "R",
              requirements: [],
              location: "HCMC",
              employmentType: "INTERN",
              experienceBand: "ENTRY",
              state: "PUBLISHED",
              rowRevision: 2,
              contentRevision: 1,
              clearedContentRevision: 1,
              publishedAt: "2026-12-02T01:00:00Z",
              closedAt: null,
            },
          ],
          page: { limit: 20, hasMore: false, nextCursor: null },
        });
      }
      if (url === `/api/v1/companies/${companyId}/dashboard`)
        return Response.json({ submitted: 3, inReview: 1, offered: 2, rejected: 1 });
      if (url === `/api/v1/companies/${companyId}/applications/${appFrozen}`) {
        return Response.json(
          {
            applicationId: appFrozen,
            jobId,
            stage: "IN_REVIEW",
            revision: 2,
            submittedAt: "2026-12-02T01:00:00Z",
            subjectRevoked: true,
            history: [
              {
                revision: 1,
                priorStage: null,
                stage: "SUBMITTED",
                actorKind: "CANDIDATE",
                occurredAt: "2026-12-02T01:00:00Z",
              },
            ],
          },
          { headers: { "X-Correlation-Id": "cid-rec-frozen" } },
        );
      }
      if (url === `/api/v1/companies/${companyId}/applications/${appLive}`) {
        return new Promise<Response>((resolve) => {
          resolveSlowLive = resolve;
        });
      }
      if (
        url === `/api/v1/companies/${companyId}/applications/${appLive}/stages` &&
        init?.method === "POST"
      ) {
        return Response.json(
          {
            status: 409,
            errorCode: "APPLICATION_HISTORY_FROZEN",
            message: "Frozen",
            correlationId: "cid-move-frozen",
            timestamp: "2026-12-02T00:00:00Z",
            path: url,
            retryable: false,
          },
          { status: 409, headers: { "X-Correlation-Id": "cid-move-frozen" } },
        );
      }
      if (url.startsWith(`/api/v1/companies/${companyId}/applications`)) {
        return Response.json({
          items: [
            {
              applicationId: appLive,
              jobId,
              stage: "IN_REVIEW",
              revision: 2,
              submittedAt: "2026-12-02T01:05:00Z",
              subjectRevoked: false,
              history: [],
            },
            {
              applicationId: appFrozen,
              jobId,
              stage: "IN_REVIEW",
              revision: 2,
              submittedAt: "2026-12-02T01:00:00Z",
              subjectRevoked: true,
              history: [],
            },
          ],
          page: { limit: 20, hasMore: false, nextCursor: null },
        });
      }
      if (url.startsWith(`/api/v1/companies/${companyId}/shortlist`)) {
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
  const user = userEvent.setup();

  expect(await screen.findByText(/Total tracked applications:/i)).toHaveTextContent(
    "Total tracked applications: 7",
  );
  expect(screen.getByRole("navigation", { name: "Recruiter workspace sections" })).toBeVisible();

  // Inspect frozen D1 application: shows History frozen badge + read-only message + correlationId.
  await user.click(screen.getByRole("button", { name: `Inspect application ${appFrozen}` }));
  const detailRegion = await screen.findByRole("region", { name: "Application detail" });
  expect(detailRegion).toHaveTextContent(/History frozen/i);
  expect(screen.getByText("cid-rec-frozen")).toBeInTheDocument();

  // Start slow inspect on appLive while detailRegion is open, then click Close details before it resolves (M-3, R2-L1)!
  const appLiveInspectBtn = screen.getByRole("button", { name: `Inspect application ${appLive}` });
  await user.click(appLiveInspectBtn);
  await user.click(screen.getByRole("button", { name: "Close details" }));
  await waitFor(() => expect(appLiveInspectBtn).toHaveFocus());
  resolveSlowLive(
    Response.json({
      applicationId: appLive,
      jobId,
      stage: "IN_REVIEW",
      revision: 2,
      submittedAt: "2026-12-02T01:05:00Z",
      subjectRevoked: false,
      history: [],
    }),
  );
  await waitFor(() => expect(screen.queryByRole("region", { name: "Application detail" })).toBeNull());

  // Open frozen detail again, then click Record offer on appLive which fails with 409 -> selectedApp MUST clear (H-4)!
  await user.click(screen.getByRole("button", { name: `Inspect application ${appFrozen}` }));
  expect(await screen.findByRole("region", { name: "Application detail" })).toBeVisible();
  await user.click(screen.getByRole("button", { name: `Record offer application ${appLive}` }));
  expect(
    await screen.findByText(/Application history is frozen because the candidate revoked/i),
  ).toBeVisible();
  expect(screen.queryByRole("region", { name: "Application detail" })).toBeNull();
});
