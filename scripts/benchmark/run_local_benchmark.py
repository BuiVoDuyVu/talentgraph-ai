"""Reproducible local k6 benchmark harness for TG-050 (mock AI only, USD 0.00).

Spins up disposable loopback-only PostgreSQL 18 (pgvector) + Redis 7.4.2 containers,
launches the packaged Spring Boot monolith without altering application.yml defaults,
seeds 10,000 synthetic profiles / 1,000 published jobs / 11,000 1536-dim embeddings /
200 applicants, executes mandatory VACUUM ANALYZE, verifies EXPLAIN (ANALYZE, BUFFERS),
runs k6 warmup + 60s steady-state measurement across 5 separated flows, verifies USD 0.00
cost_entry spend, and tears down all ephemeral processes, containers, and networks.
"""
import argparse
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import socket
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
from uuid import uuid4

ROOT = Path(__file__).resolve().parents[2]
PG_IMAGE = "pgvector/pgvector:pg18"
REDIS_IMAGE = "redis:7.4.2-alpine"
MODEL_VERSION = "mock:hash-1536:v1:1536"
ORIGIN = "http://localhost:5173"


def free_port() -> int:
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as sock:
        sock.bind(("127.0.0.1", 0))
        return int(sock.getsockname()[1])


def docker(*args: str, env: dict[str, str] | None = None, stdin: bytes | None = None,
           check: bool = True) -> str:
    proc = subprocess.run(
        ["docker", *args],
        cwd=ROOT,
        input=stdin,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        env={**os.environ, **(env or {})},
        check=check,
        timeout=240,
    )
    return proc.stdout.decode("utf-8", errors="replace").strip()


def wait_healthy(container: str) -> None:
    for _ in range(90):
        status = docker("inspect", "-f", "{{.State.Health.Status}}", container)
        if status == "healthy":
            return
        if status == "unhealthy":
            raise RuntimeError(f"Container {container} became unhealthy")
        time.sleep(1)
    raise TimeoutError(f"Container {container} failed to become healthy")


def psql_exec(container: str, sql: str, user: str = "postgres", db: str = "talentgraph_bench") -> str:
    return docker("exec", "-i", container, "psql", "-v", "ON_ERROR_STOP=1", "-U", user, "-d", db,
                  "-tA", stdin=sql.encode("utf-8"))


def http_json(method: str, url: str, payload: dict | None = None,
              headers: dict[str, str] | None = None) -> tuple[int, dict]:
    data = json.dumps(payload).encode("utf-8") if payload is not None else None
    req_headers = {"Accept": "application/json", **(headers or {})}
    if data is not None:
        req_headers["Content-Type"] = "application/json"
    req = urllib.request.Request(url, data=data, headers=req_headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            body = resp.read().decode("utf-8")
            return resp.status, json.loads(body) if body else {}
    except urllib.error.HTTPError as err:
        body = err.read().decode("utf-8", errors="replace")
        return err.code, {"raw": body}


def wait_ready(base_url: str, proc: subprocess.Popen, log_path: Path) -> None:
    for _ in range(120):
        if proc.poll() is not None:
            tail = log_path.read_text(encoding="utf-8", errors="replace").splitlines()[-30:]
            raise RuntimeError(f"Backend exited early ({proc.returncode}):\n" + "\n".join(tail))
        try:
            code, body = http_json("GET", f"{base_url}/api/v1/ready")
            if code == 200 and body.get("status") == "READY":
                return
        except Exception:
            pass
        time.sleep(1)
    tail = log_path.read_text(encoding="utf-8", errors="replace").splitlines()[-30:]
    raise TimeoutError("Backend did not become READY in 120s:\n" + "\n".join(tail))


def ensure_jar() -> Path:
    jar = ROOT / "backend/target/talentgraph-backend-0.1.0-SNAPSHOT.jar"
    mvn = shutil.which("mvn.cmd") or shutil.which("mvn") or "mvn"
    subprocess.run(
        [mvn, "-o", "-B", "-f", "backend/pom.xml", "package", "-DskipTests"],
        cwd=ROOT,
        check=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
    )
    if not jar.is_file():
        raise FileNotFoundError(f"Expected packaged JAR at {jar}")
    return jar


def seed_benchmark_corpus(pg_container: str, base_url: str, cred_pass: str) -> dict:
    # 1. Register 1 synthetic account via HTTP so Argon2id password_digest matches production encoder.
    seed_login = "tg50-seed-0"
    code, reg = http_json(
        "POST",
        f"{base_url}/api/v1/auth/registrations",
        {"login": seed_login, "password": cred_pass},
        {"Origin": ORIGIN, "X-Forwarded-For": "198.51.100.200"},
    )
    if code != 201:
        raise RuntimeError(f"Seed registration failed: status={code}")

    company_id = str(uuid4())
    summary_job_id = str(uuid4())
    zero_tail = ",0" * 1534

    # 2. Bulk seed 10,000 profiles, 1,000 jobs, 11,000 1536d vectors, 200 applicants + Stage 1 screening,
    #    plus 40 candidate accounts (with profiles) and 10 recruiter accounts (with company membership).
    sql = f"""
    INSERT INTO company(id, name, description, enabled)
    VALUES ('{company_id}'::uuid, 'TG050 Benchmark Corp', 'Synthetic benchmark dataset', TRUE);

    -- Clone Argon2id digest from tg50-seed-0 to 40 candidate + 10 recruiter benchmark accounts.
    WITH src AS (
        SELECT password_digest FROM account WHERE login = '{seed_login}'
    ),
    cands AS (
        INSERT INTO account(id, login, password_digest, role, enabled)
        SELECT gen_random_uuid(), 'tg50-cand-' || i, src.password_digest, 'CANDIDATE', TRUE
        FROM generate_series(0, 39) AS g(i), src
        RETURNING id, login
    )
    INSERT INTO profile(id, account_id, headline, location, experience_band,
                        synthetic_fixture, fixture_provenance_hash, discovery_opt_in)
    SELECT gen_random_uuid(), id, 'Benchmark Candidate ' || login, 'HCMC', 'MID',
           TRUE, repeat('1', 64), FALSE
    FROM cands;

    WITH src AS (
        SELECT password_digest FROM account WHERE login = '{seed_login}'
    ),
    recs AS (
        INSERT INTO account(id, login, password_digest, role, enabled)
        SELECT gen_random_uuid(), 'tg50-rec-' || i, src.password_digest, 'RECRUITER', TRUE
        FROM generate_series(0, 9) AS g(i), src
        RETURNING id
    )
    INSERT INTO membership(company_id, account_id, active)
    SELECT '{company_id}'::uuid, id, TRUE FROM recs;

    -- Seed 1,000 published & cleared jobs + v2 search_document + 1536d unit vectors.
    WITH gen AS (
        SELECT i,
               CASE WHEN i = 1 THEN '{summary_job_id}'::uuid ELSE gen_random_uuid() END AS job_id,
               gen_random_uuid() AS doc_id,
               lpad(to_hex(i), 64, '0') AS chash,
               0.05 + ((i - 1) * 0.0029) AS theta,
               CASE (i % 3) WHEN 0 THEN 'HCMC' WHEN 1 THEN 'Hanoi' ELSE 'Da Nang' END AS loc
        FROM generate_series(1, 1000) AS g(i)
    ),
    ins_job AS (
        INSERT INTO job(
            id, company_id, title, description, requirements_text, requirements,
            location, employment_type, experience_band, state,
            published_at, content_revision, row_revision, cleared_content_revision
        )
        SELECT job_id, '{company_id}'::uuid,
               'Backend Engineer ' || i,
               'Synthetic Java Spring Boot PostgreSQL pgvector distributed systems role ' || i,
               'Java Spring PostgreSQL Redis RabbitMQ',
               '[]'::jsonb,
               loc, 'FULL_TIME', 'MID', 'PUBLISHED',
               CURRENT_TIMESTAMP, 1, 1, 1
        FROM gen
        RETURNING id
    ),
    ins_doc AS (
        INSERT INTO search_document(
            id, job_id, authorized_text, source_revision, content_hash,
            fts_vector, projection_version, canonical_skill_ids,
            experience_band, location, employment_type
        )
        SELECT doc_id, job_id,
               'Backend Engineer ' || i || ' Java Spring Boot PostgreSQL pgvector bq' || ((i - 1) % 500),
               1, chash,
               to_tsvector('simple', 'java spring postgresql backend engineer role bq' || ((i - 1) % 500)),
               'v2', ARRAY[gen_random_uuid()], 'MID', loc, 'FULL_TIME'
        FROM gen
        RETURNING id
    )
    INSERT INTO embedding(document_id, model_version, content_hash, vec, dimensions)
    SELECT doc_id, '{MODEL_VERSION}', chash,
           ('[' || round(cos(theta)::numeric, 6)::text || ',' || round(sin(theta)::numeric, 6)::text || '{zero_tail}]')::vector,
           1536
    FROM gen;

    -- Seed 10,000 synthetic opted-in profiles + v2 search_document + 1536d unit vectors.
    WITH src AS (
        SELECT password_digest FROM account WHERE login = '{seed_login}'
    ),
    gen AS (
        SELECT i,
               gen_random_uuid() AS acc_id,
               gen_random_uuid() AS prof_id,
               gen_random_uuid() AS doc_id,
               lpad(to_hex(100000 + i), 64, '0') AS chash,
               0.05 + ((i - 1) * 0.00029) AS theta,
               CASE (i % 3) WHEN 0 THEN 'HCMC' WHEN 1 THEN 'Hanoi' ELSE 'Da Nang' END AS loc
        FROM generate_series(1, 10000) AS g(i)
    ),
    ins_acc AS (
        INSERT INTO account(id, login, password_digest, role, enabled)
        SELECT acc_id, 'tg50-corp-' || i, src.password_digest, 'CANDIDATE', TRUE
        FROM gen, src
        RETURNING id
    ),
    ins_prof AS (
        INSERT INTO profile(id, account_id, headline, location, experience_band,
                            synthetic_fixture, fixture_provenance_hash, discovery_opt_in)
        SELECT prof_id, acc_id, 'Synthetic Engineer ' || i, loc, 'MID',
               TRUE, repeat('2', 64), TRUE
        FROM gen
        RETURNING id
    ),
    ins_doc AS (
        INSERT INTO search_document(
            id, profile_id, authorized_text, source_revision, content_hash,
            fts_vector, projection_version, canonical_skill_ids,
            experience_band, location, employment_type
        )
        SELECT doc_id, prof_id,
               'Synthetic Engineer ' || i || ' Java Spring Boot PostgreSQL pgvector',
               0, chash,
               to_tsvector('simple', 'java spring postgresql backend engineer profile ' || i),
               'v2', ARRAY[gen_random_uuid()], 'MID', loc, NULL
        FROM gen
        RETURNING id
    )
    INSERT INTO embedding(document_id, model_version, content_hash, vec, dimensions)
    SELECT doc_id, '{MODEL_VERSION}', chash,
           ('[' || round(cos(theta)::numeric, 6)::text || ',' || round(sin(theta)::numeric, 6)::text || '{zero_tail}]')::vector,
           1536
    FROM gen;

    -- Seed 200 applicants + resumes + Stage 1 screening results on summary_job_id for TG-047 aggregate benchmark.
    WITH targets AS (
        SELECT id AS profile_id, row_number() OVER (ORDER BY id) AS rn
        FROM profile
        WHERE discovery_opt_in = TRUE
        LIMIT 200
    ),
    ins_app AS (
        INSERT INTO application(id, profile_id, job_id, submission_intent_digest, stage, revision, subject_revoked)
        SELECT gen_random_uuid(), profile_id, '{summary_job_id}'::uuid,
               'tg50-intent-' || rn, 'SUBMITTED', 1, (rn > 180)
        FROM targets
        RETURNING profile_id
    ),
    ins_res AS (
        INSERT INTO resume(id, profile_id, request_key, object_key, content_digest, media_type, byte_size)
        SELECT gen_random_uuid(), profile_id, gen_random_uuid(),
               'objects/tg050/' || profile_id, repeat('b', 64), 'application/pdf', 1024
        FROM targets
        WHERE rn <= 190
        RETURNING id AS resume_id, profile_id
    ),
    joined AS (
        SELECT r.resume_id, r.profile_id, t.rn, gen_random_uuid() AS pj_id
        FROM ins_res r JOIN targets t ON t.profile_id = r.profile_id
    ),
    ins_pj AS (
        INSERT INTO processing_job(id, resume_id, processing_version, state)
        SELECT pj_id, resume_id, 1, 'COMPLETED' FROM joined
        RETURNING id
    )
    INSERT INTO cv_screening_result(
        processing_job_id, profile_id, resume_id, screening_status, reason_codes,
        evidence_summary, confidence_level, rule_version,
        retry_eligible, human_review_required, stage2_eligible, review_decision
    )
    SELECT pj_id, profile_id, resume_id,
           CASE WHEN rn <= 120 THEN 'VALID' WHEN rn <= 160 THEN 'NEEDS_REVIEW' ELSE 'QUARANTINED' END,
           ARRAY['SYNTHETIC'], 'Synthetic Stage 1 benchmark summary', 'HIGH', 'stage1-v2.0.0',
           FALSE, (rn > 120 AND rn <= 160), (rn <= 120), NULL
    FROM joined;
    """
    psql_exec(pg_container, sql)

    # Mandatory VACUUM ANALYZE before any EXPLAIN or k6 benchmark (clears GIN pending lists & builds stats).
    vacuum_sql = "\n".join(
        f"VACUUM ANALYZE public.{tbl};"
        for tbl in (
            "embedding", "search_document", "job", "profile", "application",
            "resume", "cv_screening_result", "processing_job", "company",
            "membership", "account", "session",
        )
    )
    psql_exec(pg_container, vacuum_sql)

    # Verify dataset counts and HNSW index usage after VACUUM ANALYZE.
    counts_raw = psql_exec(
        pg_container,
        "SELECT (SELECT count(*) FROM profile WHERE discovery_opt_in = TRUE), "
        "(SELECT count(*) FROM job WHERE state = 'PUBLISHED'), "
        "(SELECT count(*) FROM embedding WHERE dimensions = 1536), "
        "(SELECT count(*) FROM application WHERE job_id = '" + summary_job_id + "'::uuid);",
    )
    explain_hnsw = psql_exec(
        pg_container,
        f"""
        BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;
        SET LOCAL hnsw.iterative_scan = strict_order;
        EXPLAIN (ANALYZE, BUFFERS)
        WITH compatible AS (
            SELECT elig.id,
                   ((e.vec::vector(1536)) <=> '[1,0{zero_tail}]'::vector(1536)) AS raw_distance
            FROM embedding e
            JOIN LATERAL (
                SELECT j.id
                FROM search_document sd
                JOIN job j ON j.id = sd.job_id
                JOIN company c ON c.id = j.company_id
                WHERE sd.id = e.document_id
                  AND sd.projection_version = 'v2'
                  AND sd.job_id IS NOT NULL
                  AND j.state = 'PUBLISHED'
                  AND j.cleared_content_revision = j.content_revision
                  AND sd.source_revision = j.content_revision
                  AND c.enabled = TRUE
                  AND e.content_hash = sd.content_hash
                LIMIT 1
            ) elig ON TRUE
            WHERE e.model_version = '{MODEL_VERSION}'
              AND e.dimensions = 1536
            ORDER BY ((e.vec::vector(1536)) <=> '[1,0{zero_tail}]'::vector(1536)) ASC
            LIMIT 84
        )
        SELECT id, round(LEAST(2.0, GREATEST(0.0, raw_distance))::numeric, 6) AS cosine_distance
        FROM compatible
        ORDER BY cosine_distance ASC, id ASC
        LIMIT 20;
        COMMIT;
        """,
    )
    if "embedding_vec_hnsw_1536" not in explain_hnsw:
        raise RuntimeError(f"Expected HNSW index scan after VACUUM ANALYZE, got:\n{explain_hnsw}")

    # 3. Authenticate 40 candidate + 10 recruiter accounts using distinct RFC 5737 X-Forwarded-For values.
    candidate_tokens: list[str] = []
    for i in range(40):
        c, body = http_json(
            "POST",
            f"{base_url}/api/v1/auth/sessions",
            {"login": f"tg50-cand-{i}", "password": cred_pass},
            {"Origin": ORIGIN, "X-Forwarded-For": f"198.51.100.{1 + i}"},
        )
        if c != 200 or "accessToken" not in body:
            raise RuntimeError(f"Candidate login {i} failed: status={c}")
        candidate_tokens.append(body["accessToken"])

    recruiter_tokens: list[str] = []
    for i in range(10):
        c, body = http_json(
            "POST",
            f"{base_url}/api/v1/auth/sessions",
            {"login": f"tg50-rec-{i}", "password": cred_pass},
            {"Origin": ORIGIN, "X-Forwarded-For": f"198.51.100.{51 + i}"},
        )
        if c != 200 or "accessToken" not in body:
            raise RuntimeError(f"Recruiter login {i} failed: status={c}")
        recruiter_tokens.append(body["accessToken"])

    # 4. Pre-fetch 120 distinct page-1 semantic cursors for separated page-2 exact-scan measurement.
    page2_cursors: list[dict] = []
    for i in range(120):
        slot = i % 10
        query = f"exact page2 cursor seed {i}"
        q_enc = urllib.parse.quote_plus(query)
        c, body = http_json(
            "GET",
            f"{base_url}/api/v1/search/jobs?mode=SEMANTIC_ONLY&query={q_enc}&limit=20",
            headers={
                "Authorization": f"Bearer {candidate_tokens[30 + slot]}",
                "X-Forwarded-For": f"198.51.100.{31 + slot}",
            },
        )
        nxt = body.get("page", {}).get("nextCursor") if isinstance(body, dict) else None
        if c != 200 or not nxt:
            raise RuntimeError(f"Failed to fetch page-2 cursor {i}: status={c}")
        page2_cursors.append({"slot": slot, "query": query, "cursor": nxt})

    return {
        "companyId": company_id,
        "summaryJobId": summary_job_id,
        "candidateTokens": candidate_tokens,
        "recruiterTokens": recruiter_tokens,
        "page2Cursors": page2_cursors,
        "counts": counts_raw,
        "explainHnsw": explain_hnsw,
    }


def extract_metric(metrics: dict, name: str) -> dict:
    m = metrics.get(name, {})
    return {
        "count": int(m.get("count", 0)),
        "min": round(float(m.get("min", 0.0)), 2),
        "avg": round(float(m.get("avg", 0.0)), 2),
        "p50": round(float(m.get("med", 0.0)), 2),
        "p90": round(float(m.get("p(90)", 0.0)), 2),
        "p95": round(float(m.get("p(95)", 0.0)), 2),
        "p99": round(float(m.get("p(99)", 0.0)), 2),
        "max": round(float(m.get("max", 0.0)), 2),
    }


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--summary-out", type=Path, default=None)
    args = parser.parse_args()

    k6 = shutil.which("k6.exe") or shutil.which("k6")
    if not k6:
        raise FileNotFoundError("k6 binary not found on PATH")
    jar = ensure_jar()

    tag = "tg050-" + uuid4().hex[:10]
    pg_port = free_port()
    redis_port = free_port()
    api_port = free_port()

    super_cred = secrets.token_hex(24)
    app_cred = secrets.token_hex(24)
    mig_cred = secrets.token_hex(24)
    redis_cred = secrets.token_hex(24)
    hmac_cred = secrets.token_hex(32)
    bench_user_cred = "Tg050Bench#" + secrets.token_hex(8)

    pg_name = f"{tag}-pg"
    redis_name = f"{tag}-redis"
    backend_proc: subprocess.Popen | None = None
    tmp_dir = Path(tempfile.mkdtemp(prefix="tg050-bench-"))
    ids: list[str] = []

    try:
        # 1. Start disposable PG18 + Redis bound strictly to 127.0.0.1 ephemeral ports.
        ids.append(docker(
            "run", "-d", "--name", pg_name,
            "-p", f"127.0.0.1:{pg_port}:5432",
            "-e", "POSTGRES_DB=talentgraph_bench",
            "-e", "POSTGRES_USER=postgres",
            "-e", "POSTGRES_PASSWORD",
            "--health-cmd", "pg_isready -h 127.0.0.1 -U postgres -d talentgraph_bench",
            "--health-interval", "3s", "--health-retries", "30",
            PG_IMAGE,
            env={"POSTGRES_PASSWORD": super_cred},
        ))
        ids.append(docker(
            "run", "-d", "--name", redis_name, "--user", "redis",
            "-p", f"127.0.0.1:{redis_port}:6379",
            "-e", "REDIS_PASSWORD",
            "--health-cmd", 'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli ping | grep -qx PONG',
            "--health-interval", "3s", "--health-retries", "30",
            REDIS_IMAGE, "sh", "-ec",
            'exec redis-server --appendonly no --save "" --maxmemory 128mb --maxmemory-policy allkeys-lru --requirepass "$REDIS_PASSWORD"',
            env={"REDIS_PASSWORD": redis_cred},
        ))
        wait_healthy(pg_name)
        wait_healthy(redis_name)

        # Bootstrap least-privilege app & migrator roles via canonical repo init script.
        docker(
            "exec", "-i",
            "-e", "POSTGRES_DB=talentgraph_bench",
            "-e", "POSTGRES_USER=postgres",
            "-e", "APP_DB_USER=talentgraph_app",
            "-e", "APP_DB_PASSWORD",
            "-e", "MIGRATOR_DB_USER=talentgraph_migrator",
            "-e", "MIGRATOR_DB_PASSWORD",
            pg_name, "sh",
            env={"APP_DB_PASSWORD": app_cred, "MIGRATOR_DB_PASSWORD": mig_cred},
            stdin=(ROOT / "infra/postgres/init-docker-postgres.sh").read_bytes(),
        )

        # 2. Launch packaged Spring Boot backend (strict mock AI, USD 0.00, production rate limits intact).
        storage_root = tmp_dir / "storage"
        journal_dir = tmp_dir / "journal"
        storage_root.mkdir()
        journal_dir.mkdir()
        backend_log = tmp_dir / "backend.log"
        backend_env = {
            **os.environ,
            "SPRING_PROFILES_ACTIVE": "local",
            "SERVER_PORT": str(api_port),
            "POSTGRES_HOST": "127.0.0.1",
            "POSTGRES_PORT": str(pg_port),
            "POSTGRES_DB": "talentgraph_bench",
            "POSTGRES_USER": "talentgraph_app",
            "POSTGRES_PASSWORD": app_cred,
            "POSTGRES_ADMIN_USER": "talentgraph_migrator",
            "POSTGRES_ADMIN_PASSWORD": mig_cred,
            "REDIS_ENABLED": "true",
            "REDIS_HOST": "127.0.0.1",
            "REDIS_PORT": str(redis_port),
            "REDIS_PASSWORD": redis_cred,
            "CACHE_HMAC_KEY": hmac_cred,
            "RABBITMQ_ENABLED": "false",
            "PROCESSING_SCHEDULER_ENABLED": "false",
            "EMBEDDING_SCHEDULER_ENABLED": "false",
            "AUTH_COOKIE_MODE": "local-http",
            "STORAGE_LOCAL_ROOT": str(storage_root),
            "REVOCATION_JOURNAL_PATH": str(journal_dir / "revocations.log"),
            "REVOCATION_JOURNAL_CHECKPOINT_PATH": str(journal_dir / "checkpoint.json"),
            "AI_PROVIDER_MODE": "mock",
            "AI_PAID_DISPATCH_ENABLED": "false",
            "AI_LIFETIME_CAP_USD": "20.000000",
            "OPENAI_API_KEY": "",
            "LOG_LEVEL": "WARN",
        }
        java_home = os.environ.get("JAVA_HOME", "")
        java_bin = (
            str(Path(java_home) / "bin" / ("java.exe" if os.name == "nt" else "java"))
            if java_home and (Path(java_home) / "bin").is_dir()
            else (shutil.which("java.exe") or shutil.which("java") or "java")
        )
        with backend_log.open("wb") as log_fh:
            backend_proc = subprocess.Popen(
                [
                    java_bin, "-Xms256m", "-Xmx768m",
                    "-Dapp.security.trusted-proxies=127.0.0.1/32",
                    "-Dapp.messaging.outbox.relay-enabled=false",
                    "-jar", str(jar),
                ],
                cwd=ROOT,
                env=backend_env,
                stdout=log_fh,
                stderr=subprocess.STDOUT,
            )
            base_url = f"http://127.0.0.1:{api_port}"
            wait_ready(base_url, backend_proc, backend_log)

            print("Seeding 10,000 profiles / 1,000 jobs / 11,000 embeddings / 200 applicants + VACUUM ANALYZE...", flush=True)
            seed_info = seed_benchmark_corpus(pg_name, base_url, bench_user_cred)
            print(f"Seeded counts (profiles|jobs|embeddings|applications): {seed_info['counts']}", flush=True)

            k6_cfg_path = tmp_dir / "k6-config.json"
            k6_cfg_path.write_text(json.dumps({
                "baseUrl": base_url,
                "companyId": seed_info["companyId"],
                "summaryJobId": seed_info["summaryJobId"],
                "candidateTokens": seed_info["candidateTokens"],
                "recruiterTokens": seed_info["recruiterTokens"],
                "page2Cursors": seed_info["page2Cursors"],
            }), encoding="utf-8")

            k6_script = ROOT / "scripts/benchmark/tg050_load_test.js"
            print("Running 10s k6 warmup...", flush=True)
            subprocess.run(
                [k6, "run", "--quiet", str(k6_script)],
                cwd=ROOT,
                env={**os.environ, "TG050_CONFIG": str(k6_cfg_path), "TG050_MODE": "warmup"},
                check=True,
            )

            k6_summary_path = tmp_dir / "k6-summary.json"
            print("Running 170s staged k6 benchmark across 5 non-overlapping flows (30s each + 5s cooldown)...", flush=True)
            subprocess.run(
                [k6, "run", "--summary-export", str(k6_summary_path), str(k6_script)],
                cwd=ROOT,
                env={**os.environ, "TG050_CONFIG": str(k6_cfg_path), "TG050_MODE": "measure"},
                check=True,
            )

            settled = psql_exec(pg_name, "SELECT COALESCE(SUM(actual_settled), 0) FROM cost_entry;")
            raw_k6 = json.loads(k6_summary_path.read_text(encoding="utf-8"))
            metrics = raw_k6["metrics"]
            total_reqs = int(metrics["http_reqs"]["count"])
            rps = round(float(metrics["http_reqs"]["rate"]), 2)
            dropped = int(metrics.get("dropped_iterations", {}).get("count", 0))
            c429 = int(metrics.get("tg_http_429", {}).get("count", 0))
            c5xx = int(metrics.get("tg_http_5xx", {}).get("count", 0))
            c_other = int(metrics.get("tg_http_other_err", {}).get("count", 0))
            err_rate = round(((c429 + c5xx + c_other) * 100.0) / max(1, total_reqs), 4)

            report = {
                "scope": "local_benchmark_synthetic_mock_ai",
                "dataset": seed_info["counts"],
                "vacuumAnalyzeExecuted": True,
                "hnswIndexVerified": "embedding_vec_hnsw_1536" in seed_info["explainHnsw"],
                "explainHnsw": seed_info["explainHnsw"],
                "settledUsd": settled,
                "durationSeconds": 170,
                "perFlowDurationSeconds": 30,
                "authenticatedAccountPool": {"candidates": 40, "recruiters": 10},
                "totalRequests": total_reqs,
                "droppedIterations": dropped,
                "achievedRps": rps,
                "achievedReqPerMin": round(rps * 60.0, 1),
                "http429": c429,
                "http5xx": c5xx,
                "httpOtherErr": c_other,
                "errorRatePercent": err_rate,
                "flows": {
                    "hybrid_page1_uncached": extract_metric(metrics, "tg_hybrid_page1_uncached_ms"),
                    "semantic_page1_hnsw": extract_metric(metrics, "tg_semantic_page1_hnsw_ms"),
                    "hybrid_page1_cached": extract_metric(metrics, "tg_hybrid_page1_cached_ms"),
                    "pipeline_screening_summary": extract_metric(metrics, "tg_pipeline_summary_ms"),
                    "semantic_page2_exact": extract_metric(metrics, "tg_semantic_page2_exact_ms"),
                },
                "overallHttpDurationMs": extract_metric(metrics, "http_req_duration"),
            }
            if args.summary_out:
                args.summary_out.parent.mkdir(parents=True, exist_ok=True)
                args.summary_out.write_text(json.dumps(report, indent=2), encoding="utf-8")
            print("\n=== TG-050 LOCAL BENCHMARK JSON ===")
            print(json.dumps({k: v for k, v in report.items() if k != "explainHnsw"}, indent=2))
            if float(settled) != 0.0:
                raise RuntimeError(f"Non-zero AI spend detected: {settled}")
            return 0
    finally:
        if backend_proc is not None and backend_proc.poll() is None:
            backend_proc.terminate()
            try:
                backend_proc.wait(timeout=15)
            except subprocess.TimeoutExpired:
                backend_proc.kill()
                backend_proc.wait(timeout=5)
        if ids:
            docker("rm", "-fv", *ids, check=False)
        shutil.rmtree(tmp_dir, ignore_errors=True)


if __name__ == "__main__":
    raise SystemExit(main())
