import { afterEach, expect, test, vi } from "vitest";
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { AuthProvider } from "../auth/AuthProvider";
import { WorkspaceRoutes } from "../../routes/WorkspaceRoutes";

const accountId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa";
const profileId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb";
const resumeId = "cccccccc-cccc-4ccc-8ccc-cccccccccccc";
const jobId = "dddddddd-dddd-4ddd-8ddd-dddddddddddd";
const resumeCleanupId = "eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee";
const profileCleanupId = "ffffffff-ffff-4fff-8fff-ffffffffffff";

function grantResponse() {
  return Response.json({
    actor: { accountId, role: "CANDIDATE" },
    accessToken: "tok-cand",
    expiresAt: new Date(Date.now() + 600_000).toISOString(),
  });
}

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

test("uploads synthetic PDF reusing Idempotency-Key across 503 retry, checks processing status, deletes resume and deletes profile with X-Profile-Id", async () => {
  let uploadAttempts = 0;
  const capturedUploadKeys: string[] = [];
  let hasProfile = true;
  let resumesList: unknown[] = [];
  let cleanupsList: unknown[] = [];
  let cleanupListCallsAfterDelete = 0;
  let capturedDeleteProfileId: string | null = null;

  vi.stubGlobal(
    "fetch",
    vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = typeof input === "string" ? input : input.toString();
      const method = (init?.method ?? "GET").toUpperCase();
      const headers = new Headers(init?.headers);

      if (url === "/api/v1/auth/sessions/refresh") return grantResponse();
      if (url === "/api/v1/me/dashboard") {
        return Response.json({ submitted: 0, inReview: 0, offered: 0, rejected: 0 });
      }
      if (url.startsWith("/api/v1/recommendations/jobs")) {
        return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
      }
      if (url.startsWith("/api/v1/saved-jobs")) {
        return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
      }
      if (url.startsWith("/api/v1/me/applications")) {
        return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
      }
      if (url === "/api/v1/profile" && method === "GET") {
        if (!hasProfile) {
          return Response.json(
            {
              status: 409,
              errorCode: "INVALID_STATE",
              message: "Conflict",
              correlationId: "cid-missing",
              timestamp: "2026-12-02T00:00:00Z",
              path: "/api/v1/profile",
              retryable: false,
            },
            { status: 409 },
          );
        }
        return Response.json(
          {
            profileId,
            revision: 0,
            headline: "Backend Intern",
            location: "HCMC",
            experienceBand: "ENTRY",
            syntheticFixture: false,
            discoveryOptIn: false,
            facts: [],
          },
          { headers: { ETag: '"0"', "X-Correlation-Id": "cid-prof" } },
        );
      }
      if (url === "/api/v1/resumes" && method === "POST") {
        uploadAttempts++;
        capturedUploadKeys.push(headers.get("Idempotency-Key") ?? "");
        if (uploadAttempts === 1) {
          return Response.json(
            {
              status: 503,
              errorCode: "TEMPORARILY_UNAVAILABLE",
              message: "Service Unavailable",
              correlationId: "cid-503",
              timestamp: "2026-12-02T00:00:00Z",
              path: "/api/v1/resumes",
              retryable: true,
            },
            { status: 503, headers: { "Retry-After": "5" } },
          );
        }
        const created = {
          resumeId,
          uploadedAt: "2026-12-02T06:00:00Z",
          byteSize: 1010,
          processingJobId: jobId,
          mediaType: "application/pdf",
          state: "PENDING",
        };
        resumesList = [created];
        return Response.json(created, { status: 202, headers: { "X-Correlation-Id": "cid-up-202" } });
      }
      if (url.startsWith("/api/v1/resumes") && method === "GET") {
        return Response.json({ items: resumesList, page: { limit: 20, hasMore: false, nextCursor: null } });
      }
      if (url === `/api/v1/processing-jobs/${jobId}` && method === "GET") {
        return Response.json({
          jobId,
          resumeId,
          state: "FAILED",
          attemptCount: 1,
          failureCode: "SCAN_ONLY_UNSUPPORTED",
        });
      }
      if (url === `/api/v1/resumes/${resumeId}` && method === "DELETE") {
        resumesList = [];
        const receipt = {
          cleanupId: resumeCleanupId,
          targetScope: "RESUME",
          targetId: resumeId,
          state: "PENDING",
          steps: [
            { name: "SOURCE", status: "PENDING" },
            { name: "DERIVED", status: "PENDING" },
            { name: "PROJECTIONS", status: "DONE" },
          ],
          requestedAt: "2026-12-02T06:01:00Z",
          completedAt: null,
        };
        cleanupsList = [receipt];
        return Response.json(receipt, { status: 202, headers: { "X-Correlation-Id": "cid-del-res" } });
      }
      if (url === "/api/v1/profile" && method === "DELETE") {
        capturedDeleteProfileId = headers.get("X-Profile-Id");
        hasProfile = false;
        const receipt = {
          cleanupId: profileCleanupId,
          targetScope: "PROFILE",
          targetId: profileId,
          state: "PENDING",
          steps: [
            { name: "SOURCE", status: "PENDING" },
            { name: "DERIVED", status: "PENDING" },
            { name: "PROJECTIONS", status: "DONE" },
          ],
          requestedAt: "2026-12-02T06:02:00Z",
          completedAt: null,
        };
        cleanupsList = [receipt, ...cleanupsList];
        return Response.json(receipt, { status: 202, headers: { "X-Correlation-Id": "cid-del-prof" } });
      }
      if (url === `/api/v1/cleanups/${profileCleanupId}` && method === "GET") {
        return Response.json({
          cleanupId: profileCleanupId,
          targetScope: "PROFILE",
          targetId: profileId,
          state: "COMPLETED",
          steps: [
            { name: "SOURCE", status: "DONE" },
            { name: "DERIVED", status: "DONE" },
            { name: "PROJECTIONS", status: "DONE" },
          ],
          requestedAt: "2026-12-02T06:02:00Z",
          completedAt: "2026-12-02T06:02:05Z",
        });
      }
      if (url.startsWith("/api/v1/cleanups") && method === "GET") {
        if (!hasProfile) cleanupListCallsAfterDelete++;
        return Response.json({ items: cleanupsList, page: { limit: 20, hasMore: false, nextCursor: null } });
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

  expect(await screen.findByText(/Synthetic CV & processing \(C3\)/i)).toBeVisible();

  // Validate field-level aria-invalid/aria-describedby when submitting without file/checkbox (LOW-5).
  await user.click(screen.getByRole("button", { name: /Upload synthetic resume/i }));
  expect(screen.getByLabelText(/Synthetic PDF or DOCX fixture/i)).toHaveAttribute("aria-invalid", "true");
  expect(
    screen.getByRole("checkbox", { name: /synthetic fixture with zero real personal data/i }),
  ).toHaveAttribute("aria-invalid", "true");

  // Select synthetic PDF and confirm synthetic checkbox.
  const file = new File(["%PDF-1.4 synthetic %%EOF"], "synthetic-cv.pdf", { type: "application/pdf" });
  await user.upload(screen.getByLabelText(/Synthetic PDF or DOCX fixture/i), file);
  await user.click(screen.getByRole("checkbox", { name: /synthetic fixture with zero real personal data/i }));

  // Attempt 1 hits 503; retry reuses exact same Idempotency-Key and succeeds with 202!
  await user.click(screen.getByRole("button", { name: /Upload synthetic resume/i }));
  expect(await screen.findByText(/Retry to reuse the same upload intent safely/i)).toBeVisible();
  await user.click(screen.getByRole("button", { name: /Upload synthetic resume/i }));
  expect(await screen.findByText(/Synthetic resume accepted for processing/i)).toBeVisible();
  expect(capturedUploadKeys).toHaveLength(2);
  expect(capturedUploadKeys[0]).toBeTruthy();
  expect(capturedUploadKeys[1]).toBe(capturedUploadKeys[0]);

  // Check processing status -> surfaces SCAN_ONLY_UNSUPPORTED safe guidance without inventing percent.
  await user.click(screen.getByRole("button", { name: `Check status for resume ${resumeId}` }));
  expect(await screen.findByText(/Scan-only PDF is unsupported without OCR/i)).toBeVisible();

  // Delete resume -> calls DELETE /resumes/{id} and refreshes cleanup history.
  await user.click(screen.getByRole("button", { name: `Delete resume ${resumeId}` }));
  expect(await screen.findByText(/Resume deletion requested/i)).toBeVisible();
  expect(await screen.findByText(/RESUME cleanup/i)).toBeVisible();

  // Two-step profile deletion focus toggle: Delete profile -> Confirm (focused) -> Cancel -> Delete profile (restored) (MEDIUM-3).
  await user.click(screen.getByRole("button", { name: "Delete profile" }));
  const confirmBtn = screen.getByRole("button", { name: "Confirm delete profile" });
  await waitFor(() => expect(confirmBtn).toHaveFocus());
  await user.click(screen.getByRole("button", { name: "Cancel" }));
  const delBtnAgain = await screen.findByRole("button", { name: "Delete profile" });
  await waitFor(() => expect(delBtnAgain).toHaveFocus());

  // Confirm delete profile -> sends exact X-Profile-Id header, fires exactly ONE GET /cleanups (LOW-6), keeps C7 receipts visible!
  await user.click(delBtnAgain);
  await user.click(screen.getByRole("button", { name: "Confirm delete profile" }));
  expect(await screen.findByText(/Profile deletion submitted/i)).toBeVisible();
  expect(capturedDeleteProfileId).toBe(profileId);
  expect(await screen.findByText(/Create synthetic profile/i)).toBeVisible();
  expect(cleanupListCallsAfterDelete).toBe(1);

  // Inspect profile cleanup receipt -> moves focus into detail section, then Close restores focus to trigger button.
  const inspectBtn = await screen.findByRole("button", {
    name: `Inspect cleanup receipt ${profileCleanupId}`,
  });
  await user.click(inspectBtn);
  const detailSection = await screen.findByRole("region", { name: "Cleanup receipt detail" });
  expect(detailSection).toHaveFocus();
  expect(detailSection).toHaveTextContent(/Completed 2026-12-02T06:02:05Z/i);
  await user.click(screen.getByRole("button", { name: "Close receipt" }));
  await waitFor(() => expect(inspectBtn).toHaveFocus());
});

test("handles 415 unsupported media and 429 rate-limit retry guidance on resume upload", async () => {
  let call = 0;
  vi.stubGlobal(
    "fetch",
    vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = typeof input === "string" ? input : input.toString();
      const method = (init?.method ?? "GET").toUpperCase();
      if (url === "/api/v1/auth/sessions/refresh") return grantResponse();
      if (url === "/api/v1/profile") {
        return Response.json({
          profileId,
          revision: 0,
          headline: "Test",
          location: null,
          experienceBand: null,
          syntheticFixture: false,
          discoveryOptIn: false,
          facts: [],
        });
      }
      if (url === "/api/v1/me/dashboard")
        return Response.json({ submitted: 0, inReview: 0, offered: 0, rejected: 0 });
      if (
        url.startsWith("/api/v1/saved-jobs") ||
        url.startsWith("/api/v1/me/applications") ||
        url.startsWith("/api/v1/recommendations/jobs") ||
        (url.startsWith("/api/v1/resumes") && method === "GET") ||
        url.startsWith("/api/v1/cleanups")
      ) {
        return Response.json({ items: [], page: { limit: 20, hasMore: false, nextCursor: null } });
      }
      if (url === "/api/v1/resumes" && method === "POST") {
        call++;
        if (call === 1) {
          return Response.json(
            {
              status: 415,
              errorCode: "UNSUPPORTED_MEDIA",
              message: "Unsupported Media Type",
              correlationId: "cid-415",
              timestamp: "2026-12-02T00:00:00Z",
              path: "/api/v1/resumes",
              retryable: false,
            },
            { status: 415 },
          );
        }
        return Response.json(
          {
            status: 429,
            errorCode: "RATE_LIMITED",
            message: "Too Many Requests",
            correlationId: "cid-429",
            timestamp: "2026-12-02T00:00:00Z",
            path: "/api/v1/resumes",
            retryable: true,
          },
          { status: 429, headers: { "Retry-After": "19" } },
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
  await screen.findByText(/Synthetic CV & processing \(C3\)/i);

  const file = new File(["%PDF-1.4 bad %%EOF"], "bad.pdf", { type: "application/pdf" });
  await user.upload(screen.getByLabelText(/Synthetic PDF or DOCX fixture/i), file);
  await user.click(screen.getByRole("checkbox", { name: /synthetic fixture with zero real personal data/i }));

  await user.click(screen.getByRole("button", { name: /Upload synthetic resume/i }));
  expect(await screen.findByRole("alert")).toHaveTextContent(
    /Only text-based PDF \(\.pdf\) and DOCX \(\.docx\)/i,
  );
  expect(screen.getByLabelText(/Synthetic PDF or DOCX fixture/i)).toHaveAttribute("aria-invalid", "true");
  expect(screen.getByLabelText(/Synthetic PDF or DOCX fixture/i)).toHaveAttribute(
    "aria-describedby",
    "err-resume-file",
  );

  await user.click(screen.getByRole("button", { name: /Upload synthetic resume/i }));
  expect(await screen.findByText(/Upload rate limit reached\. Retry after 19s\./i)).toBeVisible();
});
