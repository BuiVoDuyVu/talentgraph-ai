# TG-016 Authentication & RBAC

**v0.1.0 · READY_FOR_REVIEW · 2026-12-01**

Codex submitted the implementation for independent Antigravity verification under brief v1.0.0, M2.2. Branch `feature/TG-016-auth-rbac` points at the accepted TG-015 baseline `4eec188c4688c21ecee56d91ea175983aab7b648`. The board has 15 distinct accepted task IDs out of 58. Incremental and recorded lifetime spend are USD 0.00. Independent review, technical acceptance and the local commit are pending.

## Scope and design

The five Identity handlers use the existing account and session schema. The registration boundary accepts only textual login and password fields. Only the offline provisioning service can create privileged accounts. Passwords uses Bouncy Castle's Argon2BytesGenerator with UTF-8 bytes, a random salt, PHC parameters and a two-permit admission limit. Unknown accounts pay the current hash cost. Existing credentials are rehashed on successful verification if the PHC parameters differ.

AccessTokens uses the JDK Ed25519 provider. Configure `app.auth.jwt.kid`, `app.auth.jwt.private-key` (base64 PKCS#8), `app.auth.jwt.verification-keys.<kid>` (base64 X.509), issuer and audience through external Spring configuration. During rotation keep the old verification key until outstanding access grants and their clock tolerance expire. The signing key must match the active verification key. Only local, test and postgres-it profiles permit an ephemeral pair. Restarts with ephemeral keys require a new access grant.

RefreshCookie uses a 32-byte random verifier with a SHA-256 digest in PostgreSQL. Secure mode is the default. The env templates explicitly select local-http for loopback demos. Both refresh and sign-in require a matching Origin or Referer. The servlet CORS filter runs after the correlation and security-header filters and before authorization so allowed origins receive readable error responses. A transaction locks account then session, consumes the credential and copies its original deadline. A replay in the current live epoch commits the increment before the controller returns 401. Sign-out rechecks authority under locks. A failed transaction cannot return a successful grant. If a rotated response is lost, retrying the consumed credential invalidates the epoch and requires sign-in.

The security chain maps all 65 method/template entries from TG-006. It checks identity and database state, then role, then the Self profile prerequisite. Resource ownership, company membership and operation-specific moderation checks belong to the owning handlers when implemented. The brief's public list omits browse routes in one bullet. The catalogue, role rules and owner instruction all require public GET access to jobs and company details. Future domain handlers are outside this submission. An independent test-only chain isolates the existing MVC error probes from production authorization.

An indexed join buys immediate revocation at the cost of one database read per protected call. The shared advisory lock serializes administrator creation, disablement and demotion before checking the population. A count protected only by individual account locks permits concurrent changes to remove both administrators. Per-instance buckets use a salted login digest, monotonic refill, bounded capacity and idle eviction. Multi-instance deployments require shared rate enforcement and a common signing configuration.

P3 uses the existing design tokens and controls. Registration creates a candidate, clears the password and offers sign-in. The server actor determines the workspace. Refresh requests share one in-flight promise and send the HttpOnly cookie with an empty body. The shell holds private state in memory, blocks wrong-role views and signs out with the bearer credential. See the [interview handbook](../../../INTERVIEW-HANDBOOK.md).

## Execution evidence

| Check | Codex observation |
|---|---|
| Frontend typecheck | TypeScript 5.8.3, `tsc --noEmit`, exit 0. |
| Frontend tests | Vitest 3.2.4, `vitest run`, 6 files, 32 passed. |
| Frontend build | `tsc --noEmit` and Vite 6.4.1 production build exited 0. |
| Package-script launcher | All three requested npm.cmd invocations were unavailable on the sandbox PATH. The installed package entry points above ran through Node 24 and child_process.execFileSync. Repeat the npm scripts on the independent host. |
| Compose | The Docker CLI could not discover its plugin in this sandbox. The installed docker-compose.exe ran `--env-file .env.docker.example config --quiet` and exited 0. |
| Java primitives | Standalone JUnit Platform using Java 21, the prior Maven test classpath and an installed IDE Bouncy Castle library ran IdentityPrimitivesTest. All 3 passed, none skipped. A single hash measured 373.0 ms; the sum of JVM heap-pool high-water marks was 140.0 MiB, including JVM allocations. This run used the IDE library. Repeat under the pinned Maven dependency for acceptance. |
| Memory cross-check | A separate Node Argon2id process with the same 65536 KiB, three passes, one lane, 16-byte salt and 32-byte output measured 142.5 ms. Its process peak RSS rose from 36,068 to 102,104 KiB. This is an independent cost measurement, not a backend throughput measurement. |
| Maven and PostgreSQL 18 | Online Maven resolution failed with a socket permission error. With the explicit host Maven cache, the unit and postgres-it commands stopped before compilation because the three new dependencies were absent. The sandbox did not supply TG_TEST_DB variables. There is no full Maven, MockMvc or live race result in this submission. |

## Negative-test coverage and reproduction

| Suite | Assertions to verify |
|---|---|
| IdentityPrimitivesTest | Exact password bytes, code-point limit, current PHC cost, upgrade detection, missing-account hash, semaphore saturation, measured latency, signature tampering, forbidden headers, algorithm, key, expiry, issuer, audience and typed claims. |
| IdentityWebTest | Origin and Referer before parsing, forbidden refresh media and body, missing bearer, public browse, DB failure, canonical retry headers, throttling, privileged fields and local cookie configuration. |
| AuthAndRbacIT | Duplicate candidate, disabled and unknown login, whitespace preservation, current session revocation, disable and epoch change, unknown verifier, replay commit, original deadline, role matrix, simultaneous refresh and simultaneous last-admin disable. Fixtures have per-test unique prefixes. Cleanup deletes dependent session rows first. The last-admin case requires an isolated test database with no previously enabled administrators. |
| Auth.test.tsx | Registration, client and server field errors, sign-in redirect, in-memory storage, single-flight refresh, 401 redirect, sign-out and wrong-role recovery. |

Use Java 21 and run `mvn.cmd test` in backend. Configure only the dedicated loopback talentgraph_test credentials for postgres-it and run `mvn.cmd test -Dgroups=postgres-it -Dtest.excludedGroups=`. Run both integration classes. In frontend run `npm.cmd run typecheck`, `npm.cmd test` and `npm.cmd run build`. From the root run `python -I -B docs/coordination/tasks/TG-016/verify.py` and `docker compose --env-file .env.docker.example config --quiet`. Antigravity owns independent results and the review verdict.
