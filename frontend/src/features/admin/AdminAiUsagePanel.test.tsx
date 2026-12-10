import { act, cleanup, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, expect, test, vi } from "vitest";
import { ApiFailure, type AiUsageCostEntry, type AiUsageSummary, type Page } from "../../lib/api";
import { AdminAiUsagePanel } from "./AdminAiUsagePanel";

const { fetchMeta } = vi.hoisted(() => ({ fetchMeta: vi.fn() }));
vi.mock("../auth/AuthProvider", () => ({ useAuth: () => ({ authedFetchWithMeta: fetchMeta }) }));

const summaryPath = "admin/ai-usage";
const entriesPath = "admin/ai-usage/entries";
const zero = "0.000000";
const summary: AiUsageSummary = {
  projectCapUsd: "20.000000",
  settledUsd: zero,
  outstandingHoldsUsd: zero,
  remainingAllowanceUsd: "20.000000",
  executionGateEnabled: false,
  reconciled: false,
  providerMode: "mock",
  paidDispatchEnabled: false,
  utilizationPercent: "0.00",
  alertLevel: "NONE",
  hardStopActive: true,
  averageCostPerScreenedResumeUsd: zero,
  stage1AvoidedAiCalls: 4,
  envelopes: [],
};
const entry: AiUsageCostEntry = {
  kind: "AI_EXTRACTION",
  envelopeId: null,
  occurredAt: "2026-12-10T12:00:00Z",
  operationKey: "00000000-0000-4000-8000-000000000001:1",
  state: "SETTLED",
  provider: "openai",
  modelVersion: "gpt-4.1-mini",
  inputTokens: 23,
  outputTokens: 8,
  reservedMaxUsd: "0.004000",
  actualSettledUsd: "0.001000",
};

function meta<T>(data: T, correlationId: string | null = null) {
  return { data, correlationId, etag: null };
}

function page(items: AiUsageCostEntry[], nextCursor: string | null = null): Page<AiUsageCostEntry> {
  return { items, page: { limit: 20, hasMore: nextCursor !== null, nextCursor } };
}

afterEach(() => {
  cleanup();
  fetchMeta.mockReset();
});

test("shows the exact mock cap, usage metrics and both empty states with read-only requests", async () => {
  fetchMeta.mockImplementation(async (route: string) =>
    route === summaryPath ? meta(summary) : meta(page([])),
  );
  render(<AdminAiUsagePanel onCorrelation={vi.fn()} />);

  expect(await screen.findByText("MOCK MODE (USD 0.00)")).toBeVisible();
  expect(screen.getByText("NONE")).toBeVisible();
  expect(screen.getAllByText("USD 20.000000")).toHaveLength(2);
  expect(screen.getByRole("progressbar", { name: "Lifetime budget utilization" })).toHaveValue(0);
  expect(screen.getByText("Stage 1 Avoided AI Calls")).toBeVisible();
  expect(screen.getByText("4")).toBeVisible();
  expect(screen.getByText(/USD 6 \/ 4 \/ 2 \/ 2 \/ 1 \/ 5/)).toBeVisible();
  expect(screen.getByText("No cost entries recorded.")).toBeVisible();
  expect(screen.getAllByRole("button")).toEqual([screen.getByRole("button", { name: "Refresh AI usage" })]);
  expect(fetchMeta.mock.calls).toEqual([
    [summaryPath, { method: "GET" }],
    [entriesPath, { method: "GET" }],
  ]);
});

test("shows ceiling telemetry and updates the alert and hard-stop warning on a refresh", async () => {
  const paid: AiUsageSummary = {
    ...summary,
    providerMode: "openai",
    paidDispatchEnabled: true,
    reconciled: true,
    hardStopActive: false,
    alertLevel: "ALERT_75",
    utilizationPercent: "75.00",
    envelopes: [
      {
        envelopeId: "envelope-1",
        purpose: "Synthetic extraction",
        ceilingUsd: "6.000000",
        settledUsd: "1.000000",
        outstandingHoldsUsd: "2.000000",
        remainingAllowanceUsd: "3.000000",
      },
    ],
  };
  let current = paid;
  fetchMeta.mockImplementation(async (route: string) =>
    route === summaryPath ? meta(current) : meta(page([])),
  );
  const user = userEvent.setup();
  render(<AdminAiUsagePanel onCorrelation={vi.fn()} />);

  expect(await screen.findByText("ALERT_75")).toBeVisible();
  const table = screen.getByRole("table", { name: "Budget envelopes" });
  expect(within(table).getByRole("rowheader", { name: "Synthetic extraction" })).toBeVisible();
  expect(within(table).getByText("USD 3.000000")).toBeVisible();
  expect(screen.queryByText(/Hard stop active/)).not.toBeInTheDocument();

  current = { ...paid, hardStopActive: true, alertLevel: "HARD_STOP_100", utilizationPercent: "100.00" };
  await user.click(screen.getByRole("button", { name: "Refresh AI usage" }));
  expect(await screen.findByText("HARD_STOP_100")).toBeVisible();
  expect(screen.getByText("Hard stop active. Paid dispatch is blocked.")).toBeVisible();
});

test("uses the opaque keyset cursor and returns to the first page", async () => {
  const second = {
    ...entry,
    operationKey: "00000000-0000-4000-8000-000000000002:1",
    state: "UNCERTAIN",
  } as const;
  fetchMeta.mockImplementation(async (route: string) => {
    if (route === summaryPath) return meta(summary);
    if (route.includes("?")) return meta(page([second]));
    return meta(page([entry], "signed+/cursor"));
  });
  const user = userEvent.setup();
  render(<AdminAiUsagePanel onCorrelation={vi.fn()} />);

  expect(await screen.findByRole("rowheader", { name: entry.operationKey })).toBeVisible();
  expect(screen.getByText("Settled", { exact: true })).toBeVisible();
  await user.click(screen.getByRole("button", { name: "Next page" }));
  expect(fetchMeta).toHaveBeenLastCalledWith(`${entriesPath}?cursor=signed%2B%2Fcursor`, { method: "GET" });
  expect(await screen.findByRole("rowheader", { name: second.operationKey })).toBeVisible();
  expect(screen.getByText("Uncertain")).toBeVisible();
  await user.click(screen.getByRole("button", { name: "Back to first page" }));
  expect(await screen.findByRole("rowheader", { name: entry.operationKey })).toBeVisible();
});

test("retries an independent entries error and forwards the correlation ID", async () => {
  let fail = true;
  fetchMeta.mockImplementation(async (route: string) => {
    if (route === summaryPath) return meta(summary);
    if (fail) throw new ApiFailure("unavailable", 503, "cost-read-failed");
    return meta(page([entry]), "cost-read-recovered");
  });
  const callback = vi.fn();
  const user = userEvent.setup();
  render(<AdminAiUsagePanel onCorrelation={callback} />);

  expect(await screen.findByRole("alert")).toHaveTextContent("Could not load cost entries.");
  expect(screen.getByText("MOCK MODE (USD 0.00)")).toBeVisible();
  expect(callback).toHaveBeenCalledWith("cost-read-failed");
  fail = false;
  await user.click(screen.getByRole("button", { name: "Retry cost entries" }));
  expect(await screen.findByRole("rowheader", { name: entry.operationKey })).toBeVisible();
  expect(callback).toHaveBeenCalledWith("cost-read-recovered");
});

test("ignores a stale entries response when a refresh finishes first", async () => {
  let finishOld = () => {};
  const old = new Promise((resolve) => {
    finishOld = () => resolve(meta(page([entry]), "stale"));
  });
  let first = true;
  fetchMeta.mockImplementation(async (route: string) => {
    if (route === summaryPath) return meta(summary);
    if (first) {
      first = false;
      return old;
    }
    return meta(page([]), "current");
  });
  const callback = vi.fn();
  const user = userEvent.setup();
  render(<AdminAiUsagePanel onCorrelation={callback} />);
  await user.click(screen.getByRole("button", { name: "Refresh AI usage" }));
  await waitFor(() => expect(callback).toHaveBeenCalledWith("current"));
  await act(async () => finishOld());
  expect(screen.getByText("No cost entries recorded.")).toBeVisible();
  expect(callback).not.toHaveBeenCalledWith("stale");
});
