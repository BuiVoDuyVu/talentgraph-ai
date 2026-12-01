# TG-016 Authentication & RBAC

**v0.2.0 · ACCEPTED · 2026-12-01**

Codex completed the Round 2 corrections under brief v1.0.0. Antigravity issued Round 2 REVIEW_PASS with all four findings closed at commit `13ef6b7800e2d78bee1d40f1420f978ba50c2d57` on `feature/TG-016-auth-rbac`. Codex recorded delegated technical acceptance under standing Product Owner roadmap authorization. Accepted 16/58, Phase 2 6/7. Incremental and lifetime spend are USD 0.00. See the [Round 2 verification matrix](REVIEW-REPORT.md).

## Scope and design

The five Identity handlers use the existing account and session schema. The registration boundary accepts only textual login and password fields. Only the offline provisioning service can create privileged accounts. Passwords uses Bouncy Castle's Argon2BytesGenerator with UTF-8 bytes, a random salt, PHC parameters and a two-permit admission limit. Unknown accounts pay the current hash cost. Existing credentials are rehashed on successful verification if the PHC parameters differ.

AccessTokens uses the JDK Ed25519 provider. Configure `app.auth.jwt.kid`, `app.auth.jwt.private-key` (base64 PKCS#8), `app.auth.jwt.verification-keys.<kid>` (base64 X.509), issuer and audience through external Spring configuration. During rotation keep the old verification key until outstanding access grants and their clock tolerance expire. The signing key must match the active verification key. Only local, test and postgres-it profiles permit an ephemeral pair. Restarts with ephemeral keys require a new access grant.

RefreshCookie uses a 32-byte random verifier with a SHA-256 digest in PostgreSQL. Secure mode is the default. The env templates explicitly select local-http for loopback demos. Both refresh and sign-in require a matching Origin or Referer. The servlet CORS filter runs after the correlation and security-header filters and before authorization so allowed origins receive readable error responses. A transaction locks account then session, consumes the credential and copies its original deadline. A replay in the current live epoch commits the increment before the controller returns 401. Sign-out rechecks authority under locks. A failed transaction cannot return a successful grant. If a rotated response is lost, retrying the consumed credential invalidates the epoch and requires sign-in.

The security chain maps all 65 method/template entries from TG-006. It checks identity and database state, then role, then the Self profile prerequisite. Resource ownership, company membership and operation-specific moderation checks belong to the owning handlers when implemented. The brief's public list omits browse routes in one bullet. The catalogue, role rules and owner instruction all require public GET access to jobs and company details. Future domain handlers are outside this submission. An independent test-only chain isolates the existing MVC error probes from production authorization.

An indexed join buys immediate revocation at the cost of one database read per protected call. The shared advisory lock serializes administrator creation, disablement and demotion before checking the population. A count protected only by individual account locks permits concurrent changes to remove both administrators. Per-instance buckets use a salted login digest, monotonic refill, bounded capacity and idle eviction. Multi-instance deployments require shared rate enforcement and a common signing configuration.

P3 uses the existing design tokens and controls. Registration creates a candidate, clears the password and offers sign-in. The server actor determines the workspace. Refresh requests share one in-flight promise and send the HttpOnly cookie with an empty body. The shell holds private state in memory, blocks wrong-role views and signs out with the bearer credential. See the [interview handbook](../../../INTERVIEW-HANDBOOK.md).

## Session coordination

`session.ts` serializes session mutations and coalesces overlapping refreshes. A queued refresh reuses a live grant when its token differs from the caller's token. `session.worker.ts` shares one coordinator across connected MessagePorts and publishes changes to each tab. `sessionClient.ts` connects to that worker or, when SharedWorker is unavailable, discovers active same-origin fallback clients by their lifetime Web Locks.

Each fallback command holds the origin-wide command lock while querying peers over BroadcastChannel. Each peer replies with its in-memory revision and grant, including a null grant after logout. The holder adopts the newest revision before executing. A delayed update cannot overwrite a newer revision. If a discovered peer misses the one-second deadline, the command fails before issuing a request. In browsers lacking either Web Locks or BroadcastChannel the fallback cannot guarantee cross-tab single-flight.

## Round 1 dispositions submitted for verification

| Finding | Correction in v0.2.0 |
|---|---|
| TG16-F-001 | Upgraded org.bouncycastle:bcprov-jdk18on from 1.80 to 1.87 for CVE-2025-14813, CVE-2026-8763, CVE-2026-13506 and CVE-2026-5598. The verifier checks the direct dependency coordinates and version. Antigravity will repeat Trivy on this revision. |
| TG16-F-002 | Added the locked snapshot exchange. Two Vitest races exercise the shared worker coordinator and two separate fallback clients. The fallback test withholds unsolicited updates. Both callers receive the same rotated grant and each test observes exactly one refresh fetch. |
| TG16-F-003 | Updated the coordinator inventory, execution evidence, verifier and versioned review records. |
| TG16-F-004 | The guard checks the previous enabled flag under the account row lock. The new PostgreSQL test expects 422 INVALID_VALUE for restoration with POLICY_VIOLATION, confirms the account remains disabled, then restores it with ACCESS_RESTORED and demotes the enabled account with POLICY_VIOLATION. |

## Execution evidence

| Revision and executor | Observed result |
|---|---|
| v0.1.0, Antigravity, Java 21 | Maven unit/MockMvc 31/31 passed. Argon2id at 64 MiB, 3 iterations, 1 lane measured 951.5 ms. The sum of JVM heap pool peaks was 158.0 MiB. |
| v0.1.0, Antigravity, live PostgreSQL 18 | 10/10 passed, including AuthAndRbacIT 6/6 with simultaneous refresh and last-admin races, and PostgresSchemaAndFlywayIT 4/4. |
| v0.1.0, Antigravity, other gates | Frontend 33/33, typecheck, build, Compose config and static verification passed. Gitleaks reported zero real leaks. Trivy identified the four Bouncy Castle findings above. |
| v0.2.0, Codex | Ran tsc --noEmit, vitest run and vite build via Node REPL execFileSync. All exited 0. Vitest passed 35/35 across six files, including 7/7 in Auth.test.tsx. |
| v0.2.0, Codex static verification | python -I -B docs/coordination/tasks/TG-016/verify.py exited 0. Checked six frozen baselines, four historical digests, 398 links and anchors, credential patterns, 15 distinct accepted IDs, 58 board rows, the dependency pin, session files and versioned events. |
| v0.2.0, Antigravity Round 2 | Static verifier and Compose config exited 0. Trivy found 0 HIGH/CRITICAL CVEs on bcprov-jdk18on:1.87. Gitleaks found 0 leaks. Java 21 Maven passed 31/31 and live PostgreSQL 18 passed 11/11 (AuthAndRbacIT 7/7 and PostgresSchemaAndFlywayIT 4/4). Frontend typecheck and Vite build passed, with Vitest 35/35. |

## Negative-test coverage and reproduction

| Suite | Assertions to verify |
|---|---|
| IdentityPrimitivesTest | Exact password bytes, code-point limit, current PHC cost, upgrade detection, missing-account hash, semaphore saturation, measured latency, signature tampering, forbidden headers, algorithm, key, expiry, issuer, audience and typed claims. |
| IdentityWebTest | Origin and Referer before parsing, forbidden refresh media and body, missing bearer, public browse, DB failure, canonical retry headers, throttling, privileged fields and local cookie configuration. |
| AuthAndRbacIT | Duplicate candidate, disabled and unknown login, whitespace preservation, current session revocation, disable and epoch change, unknown verifier, replay commit, original deadline, role matrix, simultaneous refresh and simultaneous last-admin disable. Fixtures have per-test unique prefixes. Cleanup deletes dependent session rows first. The last-admin case requires an isolated test database with no previously enabled administrators. |
| Auth.test.tsx | Registration, client and server field errors, sign-in redirect, in-memory storage, single-flight refresh, 401 redirect, sign-out and wrong-role recovery. |

Use Java 21 and run `mvn.cmd test` in backend. Configure only the dedicated loopback talentgraph_test credentials for postgres-it and run `mvn.cmd test -Dgroups=postgres-it -Dtest.excludedGroups=`. Run both integration classes. In frontend run `npm.cmd run typecheck`, `npm.cmd test` and `npm.cmd run build`. From the root run `python -I -B docs/coordination/tasks/TG-016/verify.py` and `docker compose --env-file .env.docker.example config --quiet`. Antigravity owns independent results and the review verdict.
