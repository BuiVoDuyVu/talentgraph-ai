# Phase 2 intermediate technical demo #1

TG-017 v0.1.0 · PENDING_INDEPENDENT_EXECUTION · Antigravity records the observed results, timestamps, screenshot filenames and cleanup counts in its review report. All outcomes below are expectations.

Use a fresh browser profile, the local Linux Docker engine, a free pair of ports (5173 and 8080) and an unused disposable Compose project named `tg017review`. Open `http://localhost:5173` throughout so the browser origin matches the backend. The reviewer creates one synthetic candidate with a unique handle such as `demo17-<run-id>` and a private generated password of 12–256 characters. Keep the credentials in the reviewer's session. Capture only UI, status codes and boolean results.

From the repository root, prepare a fresh private `.env.docker.local` as described in the [Compose instructions](../../../../README.md#local-docker-compose-tg-015). Use distinct disposable database credentials, `AUTH_COOKIE_MODE=local-http`, `AI_PROVIDER_MODE=mock`, disabled paid dispatch and an empty provider key. Expected spend USD 0.00. Use a clean shell with no overriding connection or port variables.

| Step | Action and expected evidence | Result |
|---|---|---|
| Start | Run `docker compose -p tg017review --env-file .env.docker.local config --quiet`, then the same prefix with `up -d --build --wait` and `ps`. Record postgres, backend and frontend healthy (3/3). | NOT_RUN |
| Public directory | Open `/`. Capture the Job directory, synthetic-data badge and live status widget. Inspect the proxied GETs to `/api/v1/health` and `/api/v1/ready`. Expect HTTP 200 with UP and READY respectively. | NOT_RUN |
| Registration | On `/auth` choose Create candidate account. Register the fresh handle. Expect HTTP 201 and the prompt to sign in. | NOT_RUN |
| Candidate | Sign in with the same credentials. Expect a successful session, a server-resolved actor in the sign-in response, a Candidate badge and `/candidate`. Capture the signed-in screen. | NOT_RUN |
| Browser storage | Evaluate `localStorage.length === 0 && sessionStorage.length === 0 && document.cookie === ''` in the fresh profile. Capture the boolean. In network tools verify the scoped refresh cookie has HttpOnly and SameSite=Strict without expanding or capturing its value. | NOT_RUN |
| Role boundary | Visit `/admin` while signed in as the candidate. Capture Access restricted and verify that no admin data or controls appear. | NOT_RUN |
| Revocation | In private network tools use the access token from the sign-in response to issue a same-origin GET to `/api/v1/me` with Bearer authorization. Confirm 200 and keep the request available for replay. Sign out. Expect `DELETE /api/v1/auth/sessions/current` to return 204. Replay the earlier GET with its original Authorization header in the same private session. Expect 401 immediately. Reopen `/candidate` and check guest access UX. Record status codes only. | NOT_RUN |
| Teardown | After confirming the disposable project name, run `docker compose -p tg017review --env-file .env.docker.local down -v`. Count results from `docker ps -aq --filter label=com.docker.compose.project=tg017review` and `docker volume ls -q --filter label=com.docker.compose.project=tg017review`. Expect zero for each. | NOT_RUN |

**Feedback questions.** Can a first-time visitor tell that the directory uses synthetic data and the API is ready? Does registration make the next sign-in step clear? Do the Candidate badge, restricted page and signed-out state explain what access the user has?

**Known limitations.** This checkpoint covers foundation and access flows. Job search quality and hiring workflows belong to later milestones. Local HTTP exercises the development cookie mode. Hosted CI, production TLS and owner testing require separate evidence.
