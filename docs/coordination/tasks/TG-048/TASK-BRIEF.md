# TASK-BRIEF — TG-048: Security Hardening (Pre-Planned Tooling Addition: Gitleaks, Trivy, OWASP ZAP)

## 1. Task ID & Status
- **Task:** `TG-048` — Security Hardening (Phase 7, Milestone `M7.2 Production Readiness`)
- **Brief Version:** `v0.1.0-draft` (2026-12-01 — Pre-authored planning brief incorporating Product Owner directive to include **Gitleaks**, **Trivy**, and **OWASP ZAP** in Phase 7; **NOT active for implementation until `TG-001`–`TG-047` pass their gates**)
- **Active Roadmap Priority:** `TG-014` remains the active Phase 2 task.

## 2. Objective
Execute a full threat-model review and automated security verification pass against [SECURITY-PRIVACY-DESIGN.md](../../../security/SECURITY-PRIVACY-DESIGN.md) (`TG-008 v0.2.0`) and [ADRS.md](../../../architecture/ADRS.md) (`TG-009 v0.1.0`), adding industry-standard open-source security scanners (**Gitleaks**, **Trivy**, and **OWASP ZAP**) where no equivalent tool currently exists in the repository (`docs/` inspection on `2026-12-01` confirmed zero prior Gitleaks/Trivy/OWASP ZAP integration; only custom Python regex checks in task `verify.py` scripts exist today).

## 3. Required Phase 7 Security Tooling Additions (`USD 0` Open-Source)
1. **Gitleaks (Secret Scanning):**
   - Scan full local Git history and working tree (`gitleaks detect` / `gitleaks git`) with a tracked `.gitleaks.toml` configuration tuned to allow explicit `CHANGE_ME_LOCAL_*` and `demo@example.invalid` placeholders while failing on any real credential, private key, JWT signing key, or API token.
   - Integrate into GitHub Actions CI (`TG-054`) as a blocking check.
2. **Trivy (Dependency, Container & IaC Vulnerability Scanning):**
   - Run `trivy fs` on `backend/pom.xml`, `frontend/package-lock.json`, and IaC/Compose/Nginx configs (`TG-052`), plus `trivy image` on built local production Docker images (`backend`, `frontend`/Nginx) to detect `CRITICAL`/`HIGH` CVEs and misconfigurations.
   - Produce reproducible redacted scan reports (JSON/Markdown) and document verified remediations or risk acceptances with zero silent suppression.
3. **OWASP ZAP (Strictly Defensive Local Synthetic DAST):**
   - Run **OWASP ZAP baseline scan** (`zap-baseline.py` or official containerized ZAP against the **local synthetic-only stack** on `localhost` — NEVER against external third-party hosts or unauthorized targets!).
   - Verify security headers (`Content-Security-Policy`, `X-Content-Type-Options`, `Referrer-Policy`, `Strict-Transport-Security` under TLS proxy, `HttpOnly`/`SameSite=Strict` refresh cookies), CORS same-origin enforcement, absence of reflected XSS/SQLi/directory traversal, and clean non-disclosure (`403`/`404` policy per `A1`) on negative role/ownership probes.
   - Note per [AGENTS.md](../../../../AGENTS.md) and [scheduler runbook](../../automation/README.md): keep OWASP ZAP strictly defensive baseline verification against the local TalentGraph AI instance; do not author exploits or run unattended offensive automation via the local scheduler.

## 4. Core `TG-048` Regression Scope (Unchanged Roadmap Baseline)
- Threat-model review against `TG-008 v0.2.0`: Ed25519 JWT + rotating `HttpOnly` refresh cookie replay detection, Argon2id bounded login throttling, RBAC & resource-ownership negative tests, synthetic-fixture HMAC verification (`ADR-008`), `audit_event` `INSERT`-only + `audit_event_redacted` view boundary, revocation journal replay (`revocation_cursor`), safe resume parser bounds (zip bombs/oversized/malformed PDF/DOCX), and fail-closed `USD 10` AI budget guard.
- Coordinate with `TG-054` (CI/CD, Backup & Rollback) so Gitleaks, Trivy, and baseline ZAP checks run reproducibly in CI workflows at `USD 0` incremental cost.

## 5. Acceptance Criteria When `TG-048` Activates
- Zero unmitigated `CRITICAL`/`HIGH` findings across security regression tests, Gitleaks, Trivy, and local synthetic OWASP ZAP baseline scan.
- All scan commands, tool versions, exact target URLs (`localhost` synthetic only), and raw/redacted outcomes recorded honestly in `TG-048/IMPLEMENTATION-REPORT.md` for independent Antigravity `REVIEW_PASS`.
- Total incremental cost remains `USD 0.00` within the `USD 10.00` lifetime ceiling.
