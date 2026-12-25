import http from "k6/http";
import { check } from "k6";
import { Counter, Trend } from "k6/metrics";
import exec from "k6/execution";

// Local benchmark inputs injected by scripts/benchmark/run_local_benchmark.py via JSON config file.
const config = JSON.parse(open(__ENV.TG050_CONFIG));
const BASE_URL = config.baseUrl;
const CANDIDATE_TOKENS = config.candidateTokens;
const RECRUITER_TOKENS = config.recruiterTokens;
const COMPANY_ID = config.companyId;
const SUMMARY_JOB_ID = config.summaryJobId;
const PAGE2_CURSORS = config.page2Cursors;
const MODE = __ENV.TG050_MODE || "measure";

const hybridUncachedLatency = new Trend("tg_hybrid_page1_uncached_ms", true);
const semanticPage1Latency = new Trend("tg_semantic_page1_hnsw_ms", true);
const hybridCachedLatency = new Trend("tg_hybrid_page1_cached_ms", true);
const pipelineSummaryLatency = new Trend("tg_pipeline_summary_ms", true);
const semanticPage2Latency = new Trend("tg_semantic_page2_exact_ms", true);

const status429 = new Counter("tg_http_429");
const status5xx = new Counter("tg_http_5xx");
const statusOtherErr = new Counter("tg_http_other_err");

function buildScenarios() {
  if (MODE === "warmup") {
    return {
      warmup: {
        executor: "constant-arrival-rate",
        rate: 10,
        timeUnit: "1s",
        duration: "10s",
        preAllocatedVUs: 10,
        maxVUs: 20,
        exec: "runWarmup",
      },
    };
  }
  return {
    // Stage 1 (0s-30s): Warm Redis cached Hybrid search + live SQL auth/revalidation (20 req/s = 1,200 req/min).
    // Warmup pre-populates all 10 candidate accounts' Redis srch entries (TTL=60s) immediately prior.
    hybrid_page1_cached: {
      executor: "constant-arrival-rate",
      startTime: "0s",
      rate: 20,
      timeUnit: "1s",
      duration: "30s",
      preAllocatedVUs: 10,
      maxVUs: 24,
      gracefulStop: "5s",
      exec: "runHybridPage1Cached",
      tags: { flow: "hybrid_page1_cached" },
    },
    // Stage 2 (35s-65s): Single-SQL COUNT(*) FILTER screening summary over 200 applicants (20 req/s = 1,200 req/min).
    pipeline_screening_summary: {
      executor: "constant-arrival-rate",
      startTime: "35s",
      rate: 20,
      timeUnit: "1s",
      duration: "30s",
      preAllocatedVUs: 10,
      maxVUs: 24,
      gracefulStop: "5s",
      exec: "runPipelineSummary",
      tags: { flow: "pipeline_screening_summary" },
    },
    // Stage 3 (70s-100s): Uncached Semantic page 1 (after == null, HNSW Index Scan on 11,000 1536d vectors).
    semantic_page1_hnsw: {
      executor: "constant-arrival-rate",
      startTime: "70s",
      rate: 8,
      timeUnit: "1s",
      duration: "30s",
      preAllocatedVUs: 8,
      maxVUs: 16,
      gracefulStop: "5s",
      exec: "runSemanticPage1Hnsw",
      tags: { flow: "semantic_page1_hnsw" },
    },
    // Stage 4 (105s-135s): Uncached Hybrid page 1 (FTS + HNSW pool=100 + RRF, distinct matching queries).
    hybrid_page1_uncached: {
      executor: "constant-arrival-rate",
      startTime: "105s",
      rate: 6,
      timeUnit: "1s",
      duration: "30s",
      preAllocatedVUs: 8,
      maxVUs: 16,
      gracefulStop: "5s",
      exec: "runHybridPage1Uncached",
      tags: { flow: "hybrid_page1_uncached" },
    },
    // Stage 5 (140s-170s): Isolated Semantic page 2 (after != null exact scan, never concurrent with page-1 HNSW).
    semantic_page2_exact: {
      executor: "constant-arrival-rate",
      startTime: "140s",
      rate: 4,
      timeUnit: "1s",
      duration: "30s",
      preAllocatedVUs: 6,
      maxVUs: 12,
      gracefulStop: "5s",
      exec: "runSemanticPage2Exact",
      tags: { flow: "semantic_page2_exact" },
    },
  };
}

export const options = {
  scenarios: buildScenarios(),
  summaryTrendStats: ["min", "avg", "med", "p(90)", "p(95)", "p(99)", "max", "count"],
};

function authHeaders(token, ipOctet) {
  return {
    Authorization: `Bearer ${token}`,
    "X-Forwarded-For": `198.51.100.${ipOctet}`,
    Accept: "application/json",
  };
}

function recordOutcome(res, trend, expectedMode) {
  trend.add(res.timings.duration);
  if (res.status === 429) {
    status429.add(1);
  } else if (res.status >= 500) {
    status5xx.add(1);
  } else if (res.status !== 200) {
    statusOtherErr.add(1);
  }
  if (expectedMode) {
    check(res, {
      "status is 200": (r) => r.status === 200,
      "retrievalMode matches": (r) => {
        if (r.status !== 200) return false;
        const body = r.json();
        return body.retrievalMode === expectedMode && body.degraded === false && Array.isArray(body.items) && body.items.length > 0;
      },
    });
  } else {
    check(res, {
      "status is 200": (r) => r.status === 200,
      "summary counts valid": (r) => {
        if (r.status !== 200) return false;
        const body = r.json();
        return body.totalApplications === 200;
      },
    });
  }
}

export function runWarmup() {
  const idx = exec.scenario.iterationInTest;
  const slot = idx % 10;
  const tok = CANDIDATE_TOKENS[20 + slot];
  http.get(`${BASE_URL}/api/v1/search/jobs?mode=HYBRID&query=java+spring+postgresql&limit=20`, {
    headers: authHeaders(tok, 21 + slot),
    tags: { flow: "warmup" },
  });
}

export function runHybridPage1Uncached() {
  const idx = exec.scenario.iterationInTest;
  const slot = idx % 10;
  const tok = CANDIDATE_TOKENS[slot];
  // Distinct query token bq<idx % 500> matches real FTS rows + HNSW pool with 0% search-page cache hit.
  const q = encodeURIComponent(`java bq${idx % 500}`);
  const res = http.get(`${BASE_URL}/api/v1/search/jobs?mode=HYBRID&query=${q}&limit=20`, {
    headers: authHeaders(tok, 1 + slot),
    tags: { flow: "hybrid_page1_uncached" },
  });
  recordOutcome(res, hybridUncachedLatency, "HYBRID");
}

export function runSemanticPage1Hnsw() {
  const idx = exec.scenario.iterationInTest;
  const slot = idx % 10;
  const tok = CANDIDATE_TOKENS[10 + slot];
  const q = encodeURIComponent(`backend vector probe ${idx}`);
  const res = http.get(`${BASE_URL}/api/v1/search/jobs?mode=SEMANTIC_ONLY&query=${q}&limit=20`, {
    headers: authHeaders(tok, 11 + slot),
    tags: { flow: "semantic_page1_hnsw" },
  });
  recordOutcome(res, semanticPage1Latency, "SEMANTIC_ONLY");
}

export function runHybridPage1Cached() {
  const idx = exec.scenario.iterationInTest;
  // 20 req/s * 30s = 600 reqs across 10 accounts => 60 reqs/account in 30s (< 120/min token bucket capacity!).
  const slot = idx % 10;
  const tok = CANDIDATE_TOKENS[20 + slot];
  const q = encodeURIComponent("java spring postgresql");
  const res = http.get(`${BASE_URL}/api/v1/search/jobs?mode=HYBRID&query=${q}&limit=20`, {
    headers: authHeaders(tok, 21 + slot),
    tags: { flow: "hybrid_page1_cached" },
  });
  recordOutcome(res, hybridCachedLatency, "HYBRID");
}

export function runPipelineSummary() {
  const idx = exec.scenario.iterationInTest;
  // 20 req/s * 30s = 600 reqs across 10 recruiter accounts => 60 reqs/account in 30s (< 120/min limit!).
  const slot = idx % 10;
  const tok = RECRUITER_TOKENS[slot];
  const res = http.get(
    `${BASE_URL}/api/v1/companies/${COMPANY_ID}/jobs/${SUMMARY_JOB_ID}/screening-summary`,
    {
      headers: authHeaders(tok, 41 + slot),
      tags: { flow: "pipeline_screening_summary" },
    }
  );
  recordOutcome(res, pipelineSummaryLatency, null);
}

export function runSemanticPage2Exact() {
  const idx = exec.scenario.iterationInTest;
  const entry = PAGE2_CURSORS[idx % PAGE2_CURSORS.length];
  const slot = entry.slot;
  const tok = CANDIDATE_TOKENS[30 + slot];
  const q = encodeURIComponent(entry.query);
  const c = encodeURIComponent(entry.cursor);
  const res = http.get(
    `${BASE_URL}/api/v1/search/jobs?mode=SEMANTIC_ONLY&query=${q}&limit=20&cursor=${c}`,
    {
      headers: authHeaders(tok, 31 + slot),
      tags: { flow: "semantic_page2_exact" },
    }
  );
  recordOutcome(res, semanticPage2Latency, "SEMANTIC_ONLY");
}
