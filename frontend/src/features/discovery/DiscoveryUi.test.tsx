import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import type { ReactNode } from "react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, expect, it, vi } from "vitest";
import { AuthProvider, useAuth } from "../auth/AuthProvider";
import { WorkspaceRoutes } from "../../routes/WorkspaceRoutes";
import { RecruiterShortlistPanel } from "../recruitment/RecruiterShortlistPanel";
import { CandidateJobSearchPanel } from "./CandidateJobSearchPanel";
import { CandidateRecommendationsPanel } from "./CandidateRecommendationsPanel";
import { RecruiterProfileSearchPanel } from "./RecruiterProfileSearchPanel";

function SignedInGate({ children }: { children: ReactNode }) {
  const { actor } = useAuth();
  return actor ? <>{children}</> : null;
}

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

const JOB_A = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaa1";
const JOB_B = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaa2";
const COMPANY_A = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbb1";
const COMPANY_B = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbb2";
const SKILL_SQL = "00000000-0000-4000-8000-000000000004";
const SKILL_INDEX = "00000000-0000-4000-8000-000000000005";
const SKILL_MODEL = "00000000-0000-4000-8000-000000000006";

const sampleJob = (jobId: string, title: string) => ({
  jobId,
  companyId: COMPANY_A,
  title,
  description: "Synthetic role description",
  requirementsText: "Java, Spring Boot, PostgreSQL",
  requirements: [],
  location: "Da Nang",
  employmentType: "FULL_TIME",
  experienceBand: "MID",
  publishedAt: "2026-12-17T00:00:00Z",
  contentRevision: 1,
});

it("renders C6 advisory AI Matching, 4-component breakdown, SUPPORTED/CONFIRMED_MISSING/UNKNOWN gaps, null preservation, Escape focus restoration, and S3 retry", async () => {
  let recCalls = 0;
  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string) => {
      if (url === "/api/v1/auth/sessions/refresh") return Response.json(candidateGrant);
      if (url.startsWith("/api/v1/recommendations/jobs?") && !url.includes("/explanation")) {
        recCalls++;
        if (recCalls === 1) {
          return Response.json(
            {
              status: 503,
              errorCode: "SEARCH_UNAVAILABLE",
              message: "Search temporarily unavailable.",
              correlationId: "cid-rec-503",
              timestamp: "2026-12-17T00:00:00Z",
              path: "/api/v1/recommendations/jobs",
              retryable: true,
            },
            { status: 503, headers: { "X-Correlation-Id": "cid-rec-503" } },
          );
        }
        return Response.json(
          {
            items: [
              {
                job: sampleJob(JOB_A, "Synthetic Backend Engineer"),
                fit: {
                  status: "AVAILABLE",
                  score: 0.725,
                  reason: "Advisory fit over 3/4 available components (not a hiring probability).",
                  evidence: ["skill: 0.500000 (weight 45)", "semantic: UNAVAILABLE"],
                },
                scoringVersion: "match-v1",
              },
              {
                job: sampleJob(JOB_B, "Synthetic Exploratory Role"),
                fit: {
                  status: "UNKNOWN",
                  score: null,
                  reason: "Insufficient evidence to compute an advisory fit score.",
                  evidence: ["skill: UNKNOWN", "semantic: UNAVAILABLE"],
                },
                scoringVersion: "match-v1",
              },
            ],
            page: { limit: 20, hasMore: false, nextCursor: null },
          },
          { headers: { "X-Correlation-Id": "cid-rec-200" } },
        );
      }
      if (url === `/api/v1/recommendations/jobs/${JOB_A}/explanation`) {
        return Response.json(
          {
            jobId: JOB_A,
            scoringVersion: "match-v1",
            components: {
              skill: {
                status: "AVAILABLE",
                score: 0.5,
                reason: "1 of 2 assessed skills are supported.",
                evidence: ["Owner-confirmed SQL"],
              },
              semantic: {
                status: "UNAVAILABLE",
                score: null,
                reason: "Compatible vector unavailable.",
                evidence: [],
              },
              experience: {
                status: "AVAILABLE",
                score: 1.0,
                reason: "Profile experience band matches job band (MID).",
                evidence: ["Profile experience band: MID", "Job experience band: MID"],
              },
              other: {
                status: "UNKNOWN",
                score: null,
                reason: "No other evidence.",
                evidence: [],
              },
            },
            gaps: [
              {
                canonicalSkillId: SKILL_SQL,
                taxonomyVersion: "mvp-1",
                status: "SUPPORTED",
                reason: "Owner confirmed SQL.",
                learningDirection: null,
              },
              {
                canonicalSkillId: SKILL_INDEX,
                taxonomyVersion: "mvp-1",
                status: "CONFIRMED_MISSING",
                reason: "Owner explicitly marked Indexing as missing.",
                learningDirection:
                  "Build practical hands-on experience with Indexing for this role's requirement.",
              },
              {
                canonicalSkillId: SKILL_MODEL,
                taxonomyVersion: "mvp-1",
                status: "UNKNOWN",
                reason: "No owner assertion recorded for this skill and taxonomy version.",
                learningDirection: null,
              },
            ],
          },
          { headers: { "X-Correlation-Id": "cid-exp-200" } },
        );
      }
      throw new Error("Unexpected fetch: " + url);
    }),
  );

  const onCid = vi.fn();
  render(
    <MemoryRouter initialEntries={["/candidate"]}>
      <AuthProvider>
        <SignedInGate>
          <CandidateRecommendationsPanel profileRevision={1} onCorrelationId={onCid} />
        </SignedInGate>
      </AuthProvider>
    </MemoryRouter>,
  );

  // S3: 503 must render error alert + Retry button and NEVER fake empty state.
  expect(await screen.findByRole("alert")).toHaveTextContent(/temporarily unavailable/i);
  expect(screen.queryByText(/No eligible published jobs available/i)).not.toBeInTheDocument();
  expect(onCid).toHaveBeenCalledWith("cid-rec-503");

  const user = userEvent.setup();
  await user.click(screen.getByRole("button", { name: "Retry matches" }));

  // Available fit shows unit score; Unknown fit preserves null as "Unknown (not scored as 0)".
  expect(await screen.findByText("Synthetic Backend Engineer")).toBeVisible();
  expect(screen.getByText("0.72 / 1.00")).toBeVisible();
  expect(screen.getByText("Unknown (not scored as 0)")).toBeVisible();
  expect(screen.getByText(/not hiring probabilities/i)).toBeVisible();

  const inspectButtons = screen.getAllByRole("button", { name: "Inspect fit & skill gaps" });
  const firstInspect = inspectButtons[0];
  expect(firstInspect).toBeDefined();
  await user.click(firstInspect!);

  const panel = await screen.findByRole("region", {
    name: "Explainable fit breakdown and skill gap analysis",
  });
  expect(within(panel).getByText("Skill alignment")).toBeVisible();
  expect(within(panel).getByText("Semantic similarity")).toBeVisible();
  expect(within(panel).getByText("Score: Unavailable")).toBeVisible();
  expect(within(panel).getByText("Score: Unknown (not scored as 0)")).toBeVisible();
  expect(within(panel).getByText("Owner confirmed SQL.")).toBeVisible();
  expect(within(panel).getByText(/Grounded practice direction:/i)).toBeVisible();
  expect(within(panel).getByText(/Build practical hands-on experience with Indexing/i)).toBeVisible();
  expect(
    within(panel).getByText(/No owner assertion recorded for this skill and taxonomy version/i),
  ).toBeVisible();
  expect(onCid).toHaveBeenCalledWith("cid-exp-200");

  // Escape closes the explanation and returns focus to the triggering button.
  await user.keyboard("{Escape}");
  await waitFor(() =>
    expect(
      screen.queryByRole("region", { name: "Explainable fit breakdown and skill gap analysis" }),
    ).not.toBeInTheDocument(),
  );
  expect(document.activeElement).toBe(firstInspect);
});

it("handles C5 Hybrid/Keyword Fallback (S2), 503 Retry (S3), filter-preserving pagination, save/unsave toggle, and Inspect fit bridge", async () => {
  const seenUrls: string[] = [];
  let searchCall = 0;

  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string, init?: RequestInit) => {
      if (url === "/api/v1/auth/sessions/refresh") return Response.json(candidateGrant);
      if (url.startsWith("/api/v1/saved-jobs?") && init?.method === "GET") {
        return Response.json({ items: [], page: { limit: 100, hasMore: false, nextCursor: null } });
      }
      if (url.startsWith("/api/v1/search/jobs?")) {
        seenUrls.push(url);
        searchCall++;
        if (searchCall === 1) {
          return Response.json(
            {
              items: [sampleJob(JOB_A, "Fallback Java Role")],
              page: { limit: 20, hasMore: true, nextCursor: "cur-page-2" },
              retrievalMode: "KEYWORD_FALLBACK",
              degraded: true,
              degradedReason: "Semantic embedding service degraded.",
              scoringVersion: "keyword-fts-1",
              modelVersion: null,
            },
            { headers: { "X-Correlation-Id": "cid-s2" } },
          );
        }
        if (searchCall === 2) {
          return Response.json(
            {
              items: [sampleJob(JOB_B, "Page Two Role")],
              page: { limit: 20, hasMore: false, nextCursor: null },
              retrievalMode: "HYBRID",
              degraded: false,
              degradedReason: null,
              scoringVersion: "hybrid-rrf-1",
              modelVersion: "mock:hash-1536:v1:1536",
            },
            { headers: { "X-Correlation-Id": "cid-p2" } },
          );
        }
        return Response.json(
          {
            status: 503,
            errorCode: "SEARCH_UNAVAILABLE",
            message: "Search temporarily unavailable.",
            correlationId: "cid-s3",
            timestamp: "2026-12-17T00:00:00Z",
            path: "/api/v1/search/jobs",
            retryable: true,
          },
          { status: 503, headers: { "X-Correlation-Id": "cid-s3" } },
        );
      }
      if (url === `/api/v1/saved-jobs/${JOB_A}` && (init?.method === "PUT" || init?.method === "DELETE")) {
        return new Response(null, { status: 204, headers: { "X-Correlation-Id": "cid-save" } });
      }
      throw new Error("Unexpected fetch: " + url + " " + init?.method);
    }),
  );

  const onInspectJob = vi.fn();
  render(
    <MemoryRouter>
      <AuthProvider>
        <CandidateJobSearchPanel onInspectJob={onInspectJob} />
      </AuthProvider>
    </MemoryRouter>,
  );
  const user = userEvent.setup();

  // Client-side validation catches malformed skill UUID without issuing a fetch.
  await user.type(screen.getByLabelText(/Required canonical skill UUIDs/i), "not-a-uuid");
  await user.click(screen.getByRole("button", { name: "Search jobs" }));
  expect(screen.getByText(/valid canonical UUID/i)).toBeVisible();
  expect(seenUrls).toHaveLength(0);

  await user.clear(screen.getByLabelText(/Required canonical skill UUIDs/i));
  await user.type(screen.getByLabelText("Search query"), "Spring Boot");
  await user.type(screen.getByLabelText("Location"), "Da Nang");
  await user.click(screen.getByRole("button", { name: "Search jobs" }));

  // S2 degraded banner precedes results and labels KEYWORD_FALLBACK.
  expect(await screen.findByText(/Keyword fallback active/i)).toBeVisible();
  expect(screen.getByText("Fallback Java Role")).toBeVisible();
  expect(seenUrls[0]).toContain("mode=HYBRID");
  expect(seenUrls[0]).toContain("query=Spring+Boot");
  expect(seenUrls[0]).toContain("location=Da+Nang");

  // Save and Unsave toggle + Inspect fit bridge.
  await user.click(screen.getByRole("button", { name: "Save Fallback Java Role" }));
  expect(await screen.findByText(/Saved Fallback Java Role/i)).toBeVisible();
  await user.click(screen.getByRole("button", { name: "Remove saved Fallback Java Role" }));
  expect(await screen.findByText(/Removed Fallback Java Role/i)).toBeVisible();

  await user.click(screen.getByRole("button", { name: "Inspect fit for Fallback Java Role" }));
  expect(onInspectJob).toHaveBeenCalledWith(JOB_A, "Fallback Java Role", expect.any(HTMLButtonElement));

  // Pagination retains committed filters and cursor.
  await user.click(screen.getByRole("button", { name: "Next search page" }));
  expect(await screen.findByText("Page Two Role")).toBeVisible();
  expect(seenUrls[1]).toContain("cursor=cur-page-2");
  expect(seenUrls[1]).toContain("query=Spring+Boot");
  expect(screen.getByText("Hybrid RRF")).toBeVisible();
  expect(screen.getByText("mock:hash-1536:v1:1536")).toBeVisible();

  // S3 503 preserves filters, shows Retry, and never claims 0 results.
  await user.click(screen.getByRole("button", { name: "Search jobs" }));
  expect(await screen.findByRole("alert")).toHaveTextContent(/temporarily unavailable/i);
  expect(screen.queryByText(/No eligible published jobs matched/i)).not.toBeInTheDocument();
  expect(screen.getByLabelText("Search query")).toHaveValue("Spring Boot");
});

it("handles R3 recruiter eligible profile search, S2 fallback, live 404 opt-out eviction, company-switch fencing, and shortlist integration", async () => {
  const PROF_1 = "cccccccc-cccc-4ccc-8ccc-ccccccccccc1";
  const PROF_2 = "cccccccc-cccc-4ccc-8ccc-ccccccccccc2";
  let resolveSlowSearch!: (res: Response) => void;

  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string, init?: RequestInit) => {
      if (url === "/api/v1/auth/sessions/refresh") return Response.json(recruiterGrant);
      if (url.startsWith(`/api/v1/companies/${COMPANY_A}/search/profiles?`)) {
        return Response.json(
          {
            items: [
              {
                profileId: PROF_1,
                headline: "Synthetic Opted-In Engineer",
                location: "Da Nang",
                experienceBand: "MID",
                skills: [{ canonicalSkillId: SKILL_SQL, taxonomyVersion: "mvp-1", value: "SQL" }],
              },
              {
                profileId: PROF_2,
                headline: "Soon Opted-Out Engineer",
                location: "Remote",
                experienceBand: "ENTRY",
                skills: [],
              },
            ],
            page: { limit: 20, hasMore: false, nextCursor: null },
            retrievalMode: "HYBRID",
            degraded: false,
            degradedReason: null,
            scoringVersion: "hybrid-rrf-1",
            modelVersion: "mock:hash-1536:v1:1536",
          },
          { headers: { "X-Correlation-Id": "cid-r3-a" } },
        );
      }
      if (url.startsWith(`/api/v1/companies/${COMPANY_B}/search/profiles?`)) {
        return new Promise<Response>((resolve) => {
          resolveSlowSearch = resolve;
        });
      }
      if (url === `/api/v1/companies/${COMPANY_A}/profiles/${PROF_2}` && init?.method === "GET") {
        return Response.json(
          {
            status: 404,
            errorCode: "NOT_FOUND",
            message: "Not Found",
            correlationId: "cid-404",
            timestamp: "2026-12-17T00:00:00Z",
            path: url,
            retryable: false,
          },
          { status: 404 },
        );
      }
      if (url === `/api/v1/companies/${COMPANY_A}/shortlist/${PROF_1}` && init?.method === "PUT") {
        return new Response(null, { status: 204, headers: { "X-Correlation-Id": "cid-sl-put" } });
      }
      throw new Error("Unexpected fetch: " + url + " " + init?.method);
    }),
  );

  const onShortlisted = vi.fn();
  const { rerender } = render(
    <MemoryRouter>
      <AuthProvider>
        <RecruiterProfileSearchPanel companyId={COMPANY_A} onShortlisted={onShortlisted} />
      </AuthProvider>
    </MemoryRouter>,
  );
  const user = userEvent.setup();

  // R3 strictly omits job-only employmentType filter.
  expect(screen.queryByLabelText(/Employment type/i)).not.toBeInTheDocument();

  await user.type(screen.getByLabelText("Search query"), "SQL");
  await user.click(screen.getByRole("button", { name: "Search eligible profiles" }));

  expect(await screen.findByText("Synthetic Opted-In Engineer")).toBeVisible();
  expect(screen.getByText("Soon Opted-Out Engineer")).toBeVisible();

  // Live 404 opt-out immediately evicts inaccessible cached profile from list.
  await user.click(
    screen.getByRole("button", {
      name: `Inspect search result Soon Opted-Out Engineer (${PROF_2.slice(0, 8)})`,
    }),
  );
  expect(await screen.findByRole("alert")).toHaveTextContent(/no longer opted in or eligible/i);
  expect(screen.queryByText("Soon Opted-Out Engineer")).not.toBeInTheDocument();

  // Manual shortlist triggers refresh callback.
  await user.click(
    screen.getByRole("button", {
      name: `Add Synthetic Opted-In Engineer (${PROF_1.slice(0, 8)}) to manual shortlist`,
    }),
  );
  expect(await screen.findByText(/added to manual company shortlist/i)).toBeVisible();
  expect(onShortlisted).toHaveBeenCalledTimes(1);

  // Switching company clears old company results and discards late responses.
  rerender(
    <MemoryRouter>
      <AuthProvider>
        <RecruiterProfileSearchPanel companyId={COMPANY_B} onShortlisted={onShortlisted} />
      </AuthProvider>
    </MemoryRouter>,
  );
  expect(screen.queryByText("Synthetic Opted-In Engineer")).not.toBeInTheDocument();
  await user.click(screen.getByRole("button", { name: "Search eligible profiles" }));
  rerender(
    <MemoryRouter>
      <AuthProvider>
        <RecruiterProfileSearchPanel companyId={COMPANY_A} onShortlisted={onShortlisted} />
      </AuthProvider>
    </MemoryRouter>,
  );
  resolveSlowSearch(
    Response.json({
      items: [
        {
          profileId: PROF_2,
          headline: "Stale Company B Leak",
          location: "Hue",
          experienceBand: "SENIOR",
          skills: [],
        },
      ],
      page: { limit: 20, hasMore: false, nextCursor: null },
      retrievalMode: "HYBRID",
      degraded: false,
      degradedReason: null,
      scoringVersion: "hybrid-rrf-1",
      modelVersion: "mock:hash-1536:v1:1536",
    }),
  );
  await waitFor(() => expect(screen.queryByText("Stale Company B Leak")).not.toBeInTheDocument());
});

it("wires C6 AI Matching & C5 Hybrid Search at the top of CandidateProfileWorkspace", async () => {
  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string, init?: RequestInit) => {
      if (url === "/api/v1/auth/sessions/refresh") return Response.json(candidateGrant);
      if (url === "/api/v1/profile" && init?.method === "GET") {
        return Response.json(
          {
            profileId: "44444444-4444-4444-8444-444444444444",
            revision: 1,
            headline: "Synthetic Candidate",
            location: "Da Nang",
            experienceBand: "MID",
            syntheticFixture: true,
            discoveryOptIn: false,
            facts: [],
          },
          { headers: { ETag: '"1"' } },
        );
      }
      if (url === "/api/v1/me/dashboard")
        return Response.json({ submitted: 0, inReview: 0, offered: 0, rejected: 0 });
      if (url.startsWith("/api/v1/recommendations/jobs")) {
        return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
      }
      if (url.startsWith("/api/v1/saved-jobs"))
        return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
      if (url.startsWith("/api/v1/me/applications"))
        return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
      if (url.startsWith("/api/v1/resumes"))
        return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
      if (url.startsWith("/api/v1/cleanups"))
        return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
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

  expect(await screen.findByRole("heading", { name: /AI Matching & Skill Gap Analysis/i })).toBeVisible();
  expect(screen.getByRole("heading", { name: /Hybrid job search/i })).toBeVisible();
  expect(screen.getByRole("link", { name: "AI Matching" })).toHaveAttribute("href", "#cand-recommendations");
  expect(screen.getByRole("link", { name: "Hybrid search" })).toHaveAttribute("href", "#cand-search");
});

it("enforces C6 profileRevision reset, inspector-dark & text-lavender contrast, C5->C6 focus return, saved-hydration race, 422 non-retry, modes, and >20 skill UUIDs", async () => {
  let resolveSlowExplain!: (res: Response) => void;
  let resolveSlowSaved!: (res: Response) => void;
  const c5ModesSeen: string[] = [];

  // 1. C6 profileRevision change clears in-flight explanation without deadlock & header has .inspector-dark.
  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string) => {
      if (url === "/api/v1/auth/sessions/refresh") return Response.json(candidateGrant);
      if (url.startsWith("/api/v1/recommendations/jobs?") && !url.includes("/explanation")) {
        return Response.json({
          items: [
            {
              job: sampleJob(JOB_A, "Revision Role"),
              fit: { status: "AVAILABLE", score: 0.9, reason: "Fit", evidence: [] },
              scoringVersion: "match-v1",
            },
          ],
          page: { limit: 20, hasMore: false, nextCursor: null },
        });
      }
      if (url === `/api/v1/recommendations/jobs/${JOB_A}/explanation`) {
        return new Promise<Response>((resolve) => {
          resolveSlowExplain = resolve;
        });
      }
      throw new Error("Unexpected fetch: " + url);
    }),
  );

  const user = userEvent.setup();
  const c6Render = render(
    <MemoryRouter initialEntries={["/candidate"]}>
      <AuthProvider>
        <SignedInGate>
          <CandidateRecommendationsPanel profileRevision={1} />
        </SignedInGate>
      </AuthProvider>
    </MemoryRouter>,
  );
  const darkHeader = (await screen.findByRole("heading", { name: /AI Matching/i })).closest(
    ".inspector-dark",
  );
  expect(darkHeader).not.toBeNull();
  expect(darkHeader?.querySelector("p.text-lavender")).not.toBeNull();

  await user.click(await screen.findByRole("button", { name: "Inspect fit & skill gaps" }));
  expect(await screen.findByText(/Loading explainable score components/i)).toBeVisible();

  // Incrementing profileRevision cancels in-flight explanation cleanly so buttons are NOT deadlocked.
  c6Render.rerender(
    <MemoryRouter initialEntries={["/candidate"]}>
      <AuthProvider>
        <SignedInGate>
          <CandidateRecommendationsPanel profileRevision={2} />
        </SignedInGate>
      </AuthProvider>
    </MemoryRouter>,
  );
  resolveSlowExplain(Response.json({ jobId: JOB_A, scoringVersion: "match-v1", components: {}, gaps: [] }));
  await waitFor(() =>
    expect(screen.queryByRole("region", { name: /Explainable fit breakdown/i })).not.toBeInTheDocument(),
  );
  expect(await screen.findByRole("button", { name: "Inspect fit & skill gaps" })).toBeEnabled();
  c6Render.unmount();

  // 2. C5 -> C6 focus restoration on Escape + C5 SEMANTIC_ONLY/KEYWORD_ONLY + >20 skills + 422 no-retry + saved hydration race.
  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string, init?: RequestInit) => {
      if (url === "/api/v1/auth/sessions/refresh") return Response.json(candidateGrant);
      if (url === "/api/v1/profile" && init?.method === "GET") {
        return Response.json(
          {
            profileId: "44444444-4444-4444-8444-444444444444",
            revision: 1,
            headline: "Synthetic Candidate",
            location: "Da Nang",
            experienceBand: "MID",
            syntheticFixture: true,
            discoveryOptIn: false,
            facts: [],
          },
          { headers: { ETag: '"1"' } },
        );
      }
      if (url === "/api/v1/me/dashboard")
        return Response.json({ submitted: 0, inReview: 0, offered: 0, rejected: 0 });
      if (url.startsWith("/api/v1/recommendations/jobs?")) {
        return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
      }
      if (url === `/api/v1/recommendations/jobs/${JOB_B}/explanation`) {
        return Response.json({
          jobId: JOB_B,
          scoringVersion: "match-v1",
          components: {
            skill: { status: "UNKNOWN", score: null, reason: "None", evidence: [] },
            semantic: { status: "UNAVAILABLE", score: null, reason: "None", evidence: [] },
            experience: { status: "AVAILABLE", score: 1, reason: "Match", evidence: [] },
            other: { status: "UNKNOWN", score: null, reason: "None", evidence: [] },
          },
          gaps: [],
        });
      }
      if (url === "/api/v1/saved-jobs?limit=100" && init?.method === "GET") {
        return new Promise<Response>((resolve) => {
          resolveSlowSaved = resolve;
        });
      }
      if (url.startsWith("/api/v1/saved-jobs?") && init?.method === "GET") {
        return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
      }
      if (url === `/api/v1/saved-jobs/${JOB_B}` && init?.method === "PUT") {
        return new Response(null, { status: 204 });
      }
      if (url.startsWith("/api/v1/search/jobs?")) {
        const parsed = new URL(url, "http://localhost");
        c5ModesSeen.push(parsed.searchParams.get("mode") ?? "");
        if (parsed.searchParams.get("query") === "invalid422") {
          return Response.json(
            {
              status: 422,
              errorCode: "INVALID_VALUE",
              message: "Invalid",
              correlationId: "cid-422",
              timestamp: "2026-12-17T00:00:00Z",
              path: "/api/v1/search/jobs",
              retryable: false,
            },
            { status: 422 },
          );
        }
        return Response.json({
          items: [sampleJob(JOB_B, "Search Only Role")],
          page: { limit: 20, hasMore: false, nextCursor: null },
          retrievalMode: parsed.searchParams.get("mode") ?? "HYBRID",
          degraded: false,
          degradedReason: null,
          scoringVersion: "semantic-v1",
          modelVersion: "mock:hash-1536:v1:1536",
        });
      }
      if (
        url.startsWith("/api/v1/me/applications") ||
        url.startsWith("/api/v1/resumes") ||
        url.startsWith("/api/v1/cleanups")
      ) {
        return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
      }
      throw new Error("Unexpected fetch: " + url);
    }),
  );

  const wsRender = render(
    <MemoryRouter initialEntries={["/candidate"]}>
      <AuthProvider>
        <WorkspaceRoutes />
      </AuthProvider>
    </MemoryRouter>,
  );

  // >20 skill UUIDs rejected client-side.
  const tooMany = Array.from(
    { length: 21 },
    (_, i) => `00000000-0000-4000-8000-${String(i + 1).padStart(12, "0")}`,
  ).join(",");
  const skillsField = await screen.findByLabelText(/Required canonical skill UUIDs/i);
  fireEvent.change(skillsField, { target: { value: tooMany } });
  await user.click(screen.getByRole("button", { name: "Search jobs" }));
  expect(screen.getByText(/at most 20 canonical skill UUIDs/i)).toBeVisible();
  fireEvent.change(skillsField, { target: { value: "" } });

  // SEMANTIC_ONLY & KEYWORD_ONLY mode selection + late saved-jobs hydration does NOT clobber Save job.
  await user.selectOptions(screen.getByLabelText("Retrieval mode"), "SEMANTIC_ONLY");
  await user.click(screen.getByRole("button", { name: "Search jobs" }));
  expect(await screen.findByText("Search Only Role")).toBeVisible();
  expect(c5ModesSeen).toContain("SEMANTIC_ONLY");

  await user.click(screen.getByRole("button", { name: "Save Search Only Role" }));
  expect(await screen.findByRole("button", { name: "Remove saved Search Only Role" })).toBeVisible();
  // Resolve stale initial saved-jobs?limit=100 (empty) AFTER toggleSaved completed: saved state must persist!
  resolveSlowSaved(Response.json({ items: [], page: { limit: 100, hasMore: false, nextCursor: null } }));
  await waitFor(() =>
    expect(screen.getByRole("button", { name: "Remove saved Search Only Role" })).toBeVisible(),
  );

  // C5 -> C6 Inspect fit displays job title even when job isn't in C6 list, and Escape returns focus to C5 trigger!
  const c5InspectBtn = screen.getByRole("button", { name: "Inspect fit for Search Only Role" });
  await user.click(c5InspectBtn);
  const expRegion = await screen.findByRole("region", { name: /Explainable fit breakdown/i });
  expect(within(expRegion).getByRole("heading", { name: /Search Only Role/i })).toBeVisible();
  await user.keyboard("{Escape}");
  await waitFor(() =>
    expect(screen.queryByRole("region", { name: /Explainable fit breakdown/i })).not.toBeInTheDocument(),
  );
  expect(document.activeElement).toBe(c5InspectBtn);

  // KEYWORD_ONLY + 422 clears stale result and does NOT render Retry search.
  await user.selectOptions(screen.getByLabelText("Retrieval mode"), "KEYWORD_ONLY");
  fireEvent.change(screen.getByLabelText("Search query"), { target: { value: "invalid422" } });
  await user.click(screen.getByRole("button", { name: "Search jobs" }));
  expect(await screen.findByRole("alert")).toHaveTextContent(/Check your search filters/i);
  expect(c5ModesSeen).toContain("KEYWORD_ONLY");
  expect(screen.queryByText("Search Only Role")).not.toBeInTheDocument();
  expect(screen.queryByRole("button", { name: "Retry search" })).not.toBeInTheDocument();
  wsRender.unmount();
});

it("enforces R3 S2 fallback, stale inspected eviction on new search, S3 503 Retry, and R5 single shortlist load", async () => {
  const PROF_1 = "cccccccc-cccc-4ccc-8ccc-ccccccccccc1";
  let r3Call = 0;
  let shortlistGets = 0;
  const user = userEvent.setup();

  // 3. R3 genuine S2 KEYWORD_FALLBACK + stale inspected eviction on new search + S3 503 Retry (no fake empty).
  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string) => {
      if (url === "/api/v1/auth/sessions/refresh") return Response.json(recruiterGrant);
      if (url.startsWith(`/api/v1/companies/${COMPANY_A}/search/profiles?`)) {
        r3Call++;
        if (r3Call === 1) {
          return Response.json({
            items: [
              {
                profileId: PROF_1,
                headline: "Fallback Candidate Projection",
                location: "Da Nang",
                experienceBand: "MID",
                skills: [],
              },
            ],
            page: { limit: 20, hasMore: false, nextCursor: null },
            retrievalMode: "KEYWORD_FALLBACK",
            degraded: true,
            degradedReason: "Vector path unavailable.",
            scoringVersion: "keyword-fts-1",
            modelVersion: null,
          });
        }
        if (r3Call === 2) {
          return Response.json({
            items: [],
            page: { limit: 20, hasMore: false, nextCursor: null },
            retrievalMode: "HYBRID",
            degraded: false,
            degradedReason: null,
            scoringVersion: "hybrid-rrf-1",
            modelVersion: "mock:hash-1536:v1:1536",
          });
        }
        return Response.json(
          {
            status: 503,
            errorCode: "SEARCH_UNAVAILABLE",
            message: "Search temporarily unavailable.",
            correlationId: "cid-r3-503",
            timestamp: "2026-12-17T00:00:00Z",
            path: url,
            retryable: true,
          },
          { status: 503 },
        );
      }
      if (url === `/api/v1/companies/${COMPANY_A}/profiles/${PROF_1}`) {
        return Response.json({
          profileId: PROF_1,
          headline: "Fallback Candidate Projection",
          location: "Da Nang",
          experienceBand: "MID",
          skills: [],
        });
      }
      if (url.startsWith(`/api/v1/companies/${COMPANY_B}/shortlist?`)) {
        shortlistGets++;
        return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
      }
      throw new Error("Unexpected fetch: " + url);
    }),
  );

  const r3Render = render(
    <MemoryRouter initialEntries={["/recruiter"]}>
      <AuthProvider>
        <SignedInGate>
          <RecruiterProfileSearchPanel companyId={COMPANY_A} />
        </SignedInGate>
      </AuthProvider>
    </MemoryRouter>,
  );

  await user.click(await screen.findByRole("button", { name: "Search eligible profiles" }));
  expect(await screen.findByText(/Keyword fallback active/i)).toBeVisible();
  expect(screen.getByText("Fallback Candidate Projection")).toBeVisible();

  // Inspect profile, then re-run search returning empty -> stale inspected detail MUST be evicted!
  await user.click(
    screen.getByRole("button", {
      name: `Inspect search result Fallback Candidate Projection (${PROF_1.slice(0, 8)})`,
    }),
  );
  expect(await screen.findByRole("button", { name: "Shortlist profile" })).toBeVisible();
  await user.click(screen.getByRole("button", { name: "Search eligible profiles" }));
  expect(await screen.findByText(/No opted-in synthetic profiles matched/i)).toBeVisible();
  expect(screen.queryByRole("button", { name: "Shortlist profile" })).not.toBeInTheDocument();

  // S3 503 shows Retry profile search and NEVER shows fake empty message.
  await user.click(screen.getByRole("button", { name: "Search eligible profiles" }));
  expect(await screen.findByRole("alert")).toHaveTextContent(/temporarily unavailable/i);
  expect(screen.getByRole("button", { name: "Retry profile search" })).toBeVisible();
  expect(screen.queryByText(/No opted-in synthetic profiles matched/i)).not.toBeInTheDocument();
  r3Render.unmount();

  // 4. R5 RecruiterShortlistPanel mounted with non-zero refreshToken fires ONLY 1 GET /shortlist.
  const r5Render = render(
    <MemoryRouter initialEntries={["/recruiter"]}>
      <AuthProvider>
        <SignedInGate>
          <RecruiterShortlistPanel companyId={COMPANY_B} refreshToken={3} />
        </SignedInGate>
      </AuthProvider>
    </MemoryRouter>,
  );
  expect(await screen.findByText(/No eligible profiles shortlisted yet/i)).toBeVisible();
  expect(shortlistGets).toBe(1);
  r5Render.unmount();
});
