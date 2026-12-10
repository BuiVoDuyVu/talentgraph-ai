import { useCallback, useEffect, useRef, useState, type ReactNode } from "react";
import { AlertBanner } from "../../components/ui/AlertBanner";
import { Button } from "../../components/ui/Button";
import { Card } from "../../components/ui/Card";
import { StatusBadge } from "../../components/ui/StatusBadge";
import {
  ApiFailure,
  type AiUsageCostEntry,
  type AiUsageEnvelope,
  type AiUsageSummary,
  type Page,
} from "../../lib/api";
import { useAuth } from "../auth/AuthProvider";

type OnCorrelation = (correlationId: string) => void;
type Read<T> = { state: "loading" } | { state: "error"; route: string } | { state: "ready"; data: T };

const SUMMARY_ROUTE = "admin/ai-usage";
const ENTRIES_ROUTE = "admin/ai-usage/entries";
const CELL = "px-3 py-3 align-top";
const AMOUNT = `${CELL} whitespace-nowrap font-mono`;

function useUsageRead<T>(defaultRoute: string, onCorrelation: OnCorrelation) {
  const { authedFetchWithMeta } = useAuth();
  const [read, setRead] = useState<Read<T>>({ state: "loading" });
  const seqRef = useRef(0);
  const load = useCallback(
    async (route: string = defaultRoute) => {
      const sequence = ++seqRef.current;
      setRead({ state: "loading" });
      try {
        const { data, correlationId } = await authedFetchWithMeta<T>(route, { method: "GET" });
        if (sequence !== seqRef.current) return;
        setRead({ state: "ready", data });
        if (correlationId) onCorrelation(correlationId);
      } catch (failure) {
        if (sequence !== seqRef.current) return;
        setRead({ state: "error", route });
        if (failure instanceof ApiFailure && failure.correlationId) onCorrelation(failure.correlationId);
      }
    },
    [authedFetchWithMeta, defaultRoute, onCorrelation],
  );
  useEffect(() => {
    void load();
    return () => {
      seqRef.current++;
    };
  }, [load]);
  return { read, load };
}

export function AdminAiUsagePanel({ onCorrelation }: { onCorrelation: OnCorrelation }) {
  const summary = useUsageRead<AiUsageSummary>(SUMMARY_ROUTE, onCorrelation);
  const entries = useUsageRead<Page<AiUsageCostEntry>>(ENTRIES_ROUTE, onCorrelation);
  const [cursor, setCursor] = useState<string>();

  function loadPage(next?: string) {
    setCursor(next);
    const query = next ? `?${new URLSearchParams({ cursor: next })}` : "";
    void entries.load(ENTRIES_ROUTE + query);
  }

  return (
    <section aria-labelledby="admin-ai-usage" className="grid min-w-0 gap-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 id="admin-ai-usage">
          AI usage <span className="text-violet-dark">&amp; lifetime budget</span>
        </h2>
        <Button
          variant="secondary"
          onClick={() => {
            void summary.load();
            loadPage();
          }}
        >
          Refresh AI usage
        </Button>
      </div>
      <UsageRead read={summary.read} label="budget summary" onRetry={summary.load}>
        {(data) => (
          <>
            <BudgetSummary summary={data} />
            <EnvelopeTable envelopes={data.envelopes} />
          </>
        )}
      </UsageRead>
      <Card className="min-w-0">
        <h3>Cost entries</h3>
        <UsageRead read={entries.read} label="cost entries" onRetry={entries.load}>
          {(page) => <CostEntries page={page} cursor={cursor} onPage={loadPage} />}
        </UsageRead>
      </Card>
    </section>
  );
}

function UsageRead<T>({
  read,
  label,
  onRetry,
  children,
}: {
  read: Read<T>;
  label: string;
  onRetry: (route: string) => Promise<void>;
  children: (data: T) => ReactNode;
}) {
  if (read.state === "loading")
    return (
      <p role="status" className="py-2">
        Loading {label}…
      </p>
    );
  if (read.state === "error")
    return (
      <div className="grid justify-items-start gap-2 py-2">
        <AlertBanner tone="error">Could not load {label}.</AlertBanner>
        <Button variant="secondary" onClick={() => void onRetry(read.route)}>
          Retry {label}
        </Button>
      </div>
    );
  return children(read.data);
}

function BudgetSummary({ summary }: { summary: AiUsageSummary }) {
  const mock = summary.providerMode === "mock" || !summary.paidDispatchEnabled;
  const alertTone =
    summary.alertLevel === "HARD_STOP_100"
      ? "bg-error-soft text-error-text"
      : summary.alertLevel === "NONE"
        ? "bg-surface-subtle text-text-primary"
        : "bg-warning-soft text-warning-text";
  return (
    <>
      <div className="flex flex-wrap items-center gap-x-4 gap-y-2 text-sm">
        {mock && <span className="chip bg-emerald-soft text-emerald-text">MOCK MODE (USD 0.00)</span>}
        <span className={`chip ${alertTone}`}>{summary.alertLevel}</span>
        <span>
          Execution gate <strong>{summary.executionGateEnabled ? "Enabled" : "Disabled"}</strong>
        </span>
        <span>
          Reconciled <strong>{summary.reconciled ? "Yes" : "No"}</strong>
        </span>
      </div>
      {mock && <AlertBanner tone="info">Mock AI creates no paid holds or provider charges.</AlertBanner>}
      {!mock && summary.hardStopActive && (
        <AlertBanner tone="warning">Hard stop active. Paid dispatch is blocked.</AlertBanner>
      )}
      <div className="grid gap-2 rounded-r-xl bg-gradient-to-br from-navy-deep to-navy-sidebar p-4 text-surface shadow-card sm:p-6">
        <h3 className="text-inherit">Lifetime Cap</h3>
        <div className="flex flex-wrap items-end justify-between gap-2 font-mono">
          <strong className="text-xl sm:text-2xl">USD {summary.projectCapUsd}</strong>
          <span>{summary.utilizationPercent}% utilized</span>
        </div>
        <progress
          className="h-2 w-full rounded bg-slate-700 accent-cyan"
          aria-label="Lifetime budget utilization"
          value={Number(summary.utilizationPercent)}
          max={100}
        />
      </div>
      <BudgetMetrics summary={summary} />
    </>
  );
}

function BudgetMetrics({ summary }: { summary: AiUsageSummary }) {
  const metrics = [
    ["Settled Spend", `USD ${summary.settledUsd}`],
    ["Outstanding Holds", `USD ${summary.outstandingHoldsUsd}`],
    ["Remaining Allowance", `USD ${summary.remainingAllowanceUsd}`],
    ["Avg Cost / Screened CV", `USD ${summary.averageCostPerScreenedResumeUsd}`],
    ["Stage 1 Avoided AI Calls", summary.stage1AvoidedAiCalls.toString()],
  ];
  return (
    <dl className="grid min-w-0 gap-3 sm:grid-cols-2 xl:grid-cols-5">
      {metrics.map(([label, value]) => (
        <div key={label} className="rounded-r-lg border border-border bg-surface p-3 shadow-card">
          <dt className="text-sm text-text-secondary">{label}</dt>
          <dd className="mt-1 break-words font-mono font-semibold">{value}</dd>
        </div>
      ))}
    </dl>
  );
}

function UsageTable({ label, columns, children }: { label: string; columns: string[]; children: ReactNode }) {
  return (
    <div className="mt-2 overflow-x-auto rounded-r-sm" role="region" tabIndex={0} aria-label={label}>
      <table className="w-full border-collapse text-left text-sm" aria-label={label}>
        <thead>
          <tr className="border-b border-border bg-surface-subtle">
            {columns.map((column) => (
              <th key={column} scope="col" className={CELL}>
                {column}
              </th>
            ))}
          </tr>
        </thead>
        <tbody className="divide-y divide-border">{children}</tbody>
      </table>
    </div>
  );
}

function EnvelopeTable({ envelopes }: { envelopes: AiUsageEnvelope[] }) {
  return (
    <Card className="min-w-0">
      <h3>Budget envelopes</h3>
      <p className="text-sm text-text-secondary">
        Envelopes are non-binding and confer no spend authorization.
      </p>
      {envelopes.length === 0 ? (
        <p className="mt-2 text-sm">
          No envelopes recorded. CR-002 reference allocations are USD 6 / 4 / 2 / 2 / 1 / 5.
        </p>
      ) : (
        <UsageTable
          label="Budget envelopes"
          columns={["Purpose", "Ceiling", "Settled", "Holds", "Remaining"]}
        >
          {envelopes.map((envelope) => (
            <tr key={envelope.envelopeId}>
              <th scope="row" className={`${CELL} break-words`}>
                {envelope.purpose}
              </th>
              <td className={AMOUNT}>USD {envelope.ceilingUsd}</td>
              <td className={AMOUNT}>USD {envelope.settledUsd}</td>
              <td className={AMOUNT}>USD {envelope.outstandingHoldsUsd}</td>
              <td className={AMOUNT}>USD {envelope.remainingAllowanceUsd}</td>
            </tr>
          ))}
        </UsageTable>
      )}
    </Card>
  );
}

function CostEntries({
  page,
  cursor,
  onPage,
}: {
  page: Page<AiUsageCostEntry>;
  cursor?: string;
  onPage: (cursor?: string) => void;
}) {
  const next = page.page.hasMore ? page.page.nextCursor : null;
  return (
    <>
      {page.items.length === 0 ? (
        <p className="mt-2 text-sm">No cost entries recorded.</p>
      ) : (
        <UsageTable
          label="Redacted cost entries"
          columns={[
            "Occurred",
            "Operation key",
            "Kind",
            "State",
            "Provider / model",
            "Tokens in / out",
            "Reserved max",
            "Actual settled",
          ]}
        >
          {page.items.map((entry) => (
            <CostEntry key={entry.operationKey} entry={entry} />
          ))}
        </UsageTable>
      )}
      {(next || cursor) && (
        <nav aria-label="Cost entry pagination" className="mt-3 flex flex-wrap gap-2">
          {cursor && (
            <Button variant="secondary" onClick={() => onPage()}>
              Back to first page
            </Button>
          )}
          {next && (
            <Button variant="secondary" onClick={() => onPage(next)}>
              Next page
            </Button>
          )}
        </nav>
      )}
    </>
  );
}

function CostEntry({ entry }: { entry: AiUsageCostEntry }) {
  return (
    <tr>
      <td className={CELL}>
        <time dateTime={entry.occurredAt}>{entry.occurredAt}</time>
      </td>
      <th scope="row" className={`${CELL} break-all font-mono font-medium`}>
        {entry.operationKey}
      </th>
      <td className={CELL}>{entry.kind}</td>
      <td className={CELL}>
        <StatusBadge status={entry.state} />
      </td>
      <td className={CELL}>
        {entry.provider ?? "Restricted"}
        {entry.modelVersion && <> / {entry.modelVersion}</>}
      </td>
      <td className={AMOUNT}>
        {entry.inputTokens ?? "—"} / {entry.outputTokens ?? "—"}
      </td>
      <td className={AMOUNT}>USD {entry.reservedMaxUsd}</td>
      <td className={AMOUNT}>{entry.actualSettledUsd === null ? "—" : `USD ${entry.actualSettledUsd}`}</td>
    </tr>
  );
}
