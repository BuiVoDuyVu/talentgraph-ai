"""Curated 48-query evaluation set (24 JOB_SEARCH + 24 PROFILE_SEARCH) with strict split separation."""

from __future__ import annotations

from dataclasses import dataclass
from typing import Final

from eval.synthetic.generator import ARCHETYPES, EXPERIENCE_BANDS, LOCATIONS
from eval.synthetic.hygiene import validate_synthetic_text
from eval.taxonomy.normalizer import is_safe_trimmed_string

VALID_ARCHETYPE_CODES: Final[frozenset[str]] = frozenset(a.code for a in ARCHETYPES)
VALID_EXPERIENCE_BANDS: Final[frozenset[str]] = frozenset(EXPERIENCE_BANDS)
VALID_LOCATIONS: Final[frozenset[str]] = frozenset(LOCATIONS)


@dataclass(frozen=True)
class EvalQuerySpec:
    query_id: str
    task_type: str  # "JOB_SEARCH" | "PROFILE_SEARCH"
    split: str  # "calibration" | "held_out"
    target_archetype: str
    query_text: str
    required_skills: tuple[str, ...]  # canonical mvp-1 display names aligned with query_text
    experience_band: str | None
    location: str | None


# 48 curated synthetic queries (16 calibration / 32 held_out; 6 queries per archetype: 3 job + 3 profile).
# Query text uses natural-language and eval-1 synonym phrasing aligned with required_skills and seniority,
# while relevance labels are computed strictly from hidden ground-truth sidecar & structured fields.
EVAL_QUERIES: Final[tuple[EvalQuerySpec, ...]] = (
    # --- backend_java (6) ---
    EvalQuerySpec(
        "Q-JOB-001", "JOB_SEARCH", "calibration", "backend_java",
        "java 21 spring-boot postgres rest apis entry backend",
        ("Java", "Spring Boot", "PostgreSQL"), "ENTRY", "Ho Chi Minh City",
    ),
    EvalQuerySpec(
        "Q-JOB-002", "JOB_SEARCH", "held_out", "backend_java",
        "jdk spring boot flyway sql junit mid modular api developer",
        ("Java", "Spring Boot", "SQL"), "MID", None,
    ),
    EvalQuerySpec(
        "Q-JOB-003", "JOB_SEARCH", "held_out", "backend_java",
        "senior java spring framework psql restful maven transactional backend",
        ("Java", "PostgreSQL", "REST API"), "SENIOR", "Ha Noi",
    ),
    EvalQuerySpec(
        "Q-PRO-001", "PROFILE_SEARCH", "calibration", "backend_java",
        "entry java springboot postgres rest api developer",
        ("Java", "Spring Boot", "PostgreSQL"), "ENTRY", None,
    ),
    EvalQuerySpec(
        "Q-PRO-002", "PROFILE_SEARCH", "held_out", "backend_java",
        "mid java 21 spring-boot sql flyway docker backend engineer",
        ("Java", "Spring Boot", "SQL"), "MID", "Ho Chi Minh City",
    ),
    EvalQuerySpec(
        "Q-PRO-003", "PROFILE_SEARCH", "held_out", "backend_java",
        "senior jdk spring framework postgresql rest apis junit linux engineer",
        ("Java", "PostgreSQL", "REST API"), "SENIOR", None,
    ),
    # --- fullstack_web (6) ---
    EvalQuerySpec(
        "Q-JOB-004", "JOB_SEARCH", "calibration", "fullstack_web",
        "entry ts reactjs nodejs postgres web application engineer",
        ("TypeScript", "React", "Node.js"), "ENTRY", None,
    ),
    EvalQuerySpec(
        "Q-JOB-005", "JOB_SEARCH", "held_out", "fullstack_web",
        "mid typescript react nextjs tailwindcss rest apis fullstack",
        ("TypeScript", "React", "REST API"), "MID", "Da Nang",
    ),
    EvalQuerySpec(
        "Q-JOB-006", "JOB_SEARCH", "held_out", "fullstack_web",
        "senior fullstack typescript node js psql vite product developer",
        ("TypeScript", "Node.js", "PostgreSQL"), "SENIOR", None,
    ),
    EvalQuerySpec(
        "Q-PRO-004", "PROFILE_SEARCH", "calibration", "fullstack_web",
        "mid react.js ts nodejs postgresql fullstack builder",
        ("TypeScript", "React", "Node.js"), "MID", None,
    ),
    EvalQuerySpec(
        "Q-PRO-005", "PROFILE_SEARCH", "held_out", "fullstack_web",
        "entry typescript reactjs rest api html5 css3 engineer",
        ("TypeScript", "React", "REST API"), "ENTRY", "Ho Chi Minh City",
    ),
    EvalQuerySpec(
        "Q-PRO-006", "PROFILE_SEARCH", "held_out", "fullstack_web",
        "senior nodejs postgres react tailwind web product developer",
        ("Node.js", "PostgreSQL", "React"), "SENIOR", None,
    ),
    # --- python_ai_data (6) ---
    EvalQuerySpec(
        "Q-JOB-007", "JOB_SEARCH", "calibration", "python_ai_data",
        "entry python3 fast-api postgres sql docker retrieval engineer",
        ("Python", "FastAPI", "PostgreSQL"), "ENTRY", None,
    ),
    EvalQuerySpec(
        "Q-JOB-008", "JOB_SEARCH", "held_out", "python_ai_data",
        "mid py fastapi redis docker search evaluation pipeline",
        ("Python", "FastAPI", "Docker"), "MID", "Ha Noi",
    ),
    EvalQuerySpec(
        "Q-JOB-009", "JOB_SEARCH", "held_out", "python_ai_data",
        "senior python sql psql django aws prometheus ai backend",
        ("Python", "SQL", "PostgreSQL"), "SENIOR", None,
    ),
    EvalQuerySpec(
        "Q-PRO-007", "PROFILE_SEARCH", "calibration", "python_ai_data",
        "mid python fastapi psql docker nlp retrieval developer",
        ("Python", "FastAPI", "PostgreSQL"), "MID", None,
    ),
    EvalQuerySpec(
        "Q-PRO-008", "PROFILE_SEARCH", "held_out", "python_ai_data",
        "entry python3 sql docker linux data evaluation engineer",
        ("Python", "SQL", "Docker"), "ENTRY", None,
    ),
    EvalQuerySpec(
        "Q-PRO-009", "PROFILE_SEARCH", "held_out", "python_ai_data",
        "senior py fastapi sql postgresql redis cicd backend specialist",
        ("Python", "FastAPI", "SQL"), "SENIOR", "Ho Chi Minh City",
    ),
    # --- devops_platform (6) ---
    EvalQuerySpec(
        "Q-JOB-010", "JOB_SEARCH", "calibration", "devops_platform",
        "mid docker k8s linux cicd terraform platform engineer",
        ("Docker", "Kubernetes", "Terraform"), "MID", None,
    ),
    EvalQuerySpec(
        "Q-JOB-011", "JOB_SEARCH", "held_out", "devops_platform",
        "senior kubernetes docker linux amazon web services prometheus grafana sre",
        ("Docker", "Kubernetes", "Linux"), "SENIOR", "Singapore - Synthetic",
    ),
    EvalQuerySpec(
        "Q-JOB-012", "JOB_SEARCH", "held_out", "devops_platform",
        "entry linux ci-cd nginx docker compose infrastructure developer",
        ("Docker", "Linux", "CI/CD"), "ENTRY", None,
    ),
    EvalQuerySpec(
        "Q-PRO-010", "PROFILE_SEARCH", "calibration", "devops_platform",
        "senior k8s docker terraform linux cicd cloud engineer",
        ("Docker", "Kubernetes", "Terraform"), "SENIOR", None,
    ),
    EvalQuerySpec(
        "Q-PRO-011", "PROFILE_SEARCH", "held_out", "devops_platform",
        "mid docker kubernetes cicd aws promql grafana reliability specialist",
        ("Docker", "Kubernetes", "CI/CD"), "MID", None,
    ),
    EvalQuerySpec(
        "Q-PRO-012", "PROFILE_SEARCH", "held_out", "devops_platform",
        "entry gnu/linux docker terraform nginx golang operations",
        ("Linux", "Docker", "Terraform"), "ENTRY", "Ha Noi",
    ),
    # --- frontend_ui (6) ---
    EvalQuerySpec(
        "Q-JOB-013", "JOB_SEARCH", "calibration", "frontend_ui",
        "entry ts reactjs html5 css3 tailwindcss design systems",
        ("TypeScript", "React", "Tailwind CSS"), "ENTRY", None,
    ),
    EvalQuerySpec(
        "Q-JOB-014", "JOB_SEARCH", "held_out", "frontend_ui",
        "mid react.js typescript css3 wcag a11y vite accessibility engineer",
        ("TypeScript", "React", "CSS"), "MID", "Ho Chi Minh City",
    ),
    EvalQuerySpec(
        "Q-JOB-015", "JOB_SEARCH", "held_out", "frontend_ui",
        "senior frontend ts html5 react nextjs tailwind vue.js graphql",
        ("TypeScript", "HTML", "Tailwind CSS"), "SENIOR", None,
    ),
    EvalQuerySpec(
        "Q-PRO-013", "PROFILE_SEARCH", "calibration", "frontend_ui",
        "mid typescript react tailwind css html css frontend developer",
        ("TypeScript", "React", "Tailwind CSS"), "MID", None,
    ),
    EvalQuerySpec(
        "Q-PRO-014", "PROFILE_SEARCH", "held_out", "frontend_ui",
        "entry reactjs ts html5 css3 wcag vite responsive ui engineer",
        ("TypeScript", "React", "HTML"), "ENTRY", None,
    ),
    EvalQuerySpec(
        "Q-PRO-015", "PROFILE_SEARCH", "held_out", "frontend_ui",
        "senior ts reactjs css3 tailwindcss next.js design system developer",
        ("React", "CSS", "Tailwind CSS"), "SENIOR", "Da Nang",
    ),
    # --- distributed_systems (6) ---
    EvalQuerySpec(
        "Q-JOB-016", "JOB_SEARCH", "calibration", "distributed_systems",
        "mid golang apache kafka rabbitmq redis postgres messaging",
        ("Go", "Kafka", "Redis"), "MID", None,
    ),
    EvalQuerySpec(
        "Q-JOB-017", "JOB_SEARCH", "held_out", "distributed_systems",
        "senior go kafka rabbitmq postgres redis k8s outbox platform",
        ("Go", "RabbitMQ", "PostgreSQL"), "SENIOR", "Remote - Vietnam",
    ),
    EvalQuerySpec(
        "Q-JOB-018", "JOB_SEARCH", "held_out", "distributed_systems",
        "entry go rust redis kafka rabbitmq docker high throughput backend",
        ("Go", "Kafka", "RabbitMQ"), "ENTRY", None,
    ),
    EvalQuerySpec(
        "Q-PRO-016", "PROFILE_SEARCH", "calibration", "distributed_systems",
        "senior golang kafka redis rabbitmq postgresql systems engineer",
        ("Go", "Kafka", "Redis"), "SENIOR", None,
    ),
    EvalQuerySpec(
        "Q-PRO-017", "PROFILE_SEARCH", "held_out", "distributed_systems",
        "mid go rabbitmq redis java docker event driven developer",
        ("Go", "RabbitMQ", "Redis"), "MID", None,
    ),
    EvalQuerySpec(
        "Q-PRO-018", "PROFILE_SEARCH", "held_out", "distributed_systems",
        "entry golang apache kafka redis psql kubernetes streaming engineer",
        ("Kafka", "Redis", "PostgreSQL"), "ENTRY", None,
    ),
    # --- systems_cpp_dotnet (6) ---
    EvalQuerySpec(
        "Q-JOB-019", "JOB_SEARCH", "calibration", "systems_cpp_dotnet",
        "mid csharp dotnet sql mysql git enterprise backend",
        ("C#", ".NET", "SQL"), "MID", None,
    ),
    EvalQuerySpec(
        "Q-JOB-020", "JOB_SEARCH", "held_out", "systems_cpp_dotnet",
        "senior c# .net core mysql cpp linux systems developer",
        ("C#", ".NET", "MySQL"), "SENIOR", "Ho Chi Minh City",
    ),
    EvalQuerySpec(
        "Q-JOB-021", "JOB_SEARCH", "held_out", "systems_cpp_dotnet",
        "entry c-sharp dotnet sql git docker cicd gradle platform",
        (".NET", "SQL", "Git"), "ENTRY", None,
    ),
    EvalQuerySpec(
        "Q-PRO-019", "PROFILE_SEARCH", "calibration", "systems_cpp_dotnet",
        "mid csharp .net sql mysql cpp enterprise engineer",
        ("C#", ".NET", "SQL"), "MID", None,
    ),
    EvalQuerySpec(
        "Q-PRO-020", "PROFILE_SEARCH", "held_out", "systems_cpp_dotnet",
        "entry c# dotnet mysql git linux backend developer",
        ("C#", ".NET", "MySQL"), "ENTRY", None,
    ),
    EvalQuerySpec(
        "Q-PRO-021", "PROFILE_SEARCH", "held_out", "systems_cpp_dotnet",
        "senior dotnet csharp sql git rest api docker systems performance",
        ("C#", "SQL", "Git"), "SENIOR", None,
    ),
    # --- generalist_intern (6) ---
    EvalQuerySpec(
        "Q-JOB-022", "JOB_SEARCH", "calibration", "generalist_intern",
        "java python sql git rest api software engineer intern",
        ("Java", "Python", "SQL"), "ENTRY", None,
    ),
    EvalQuerySpec(
        "Q-JOB-023", "JOB_SEARCH", "held_out", "generalist_intern",
        "graduate java py git restful docker junior developer",
        ("Java", "Git", "REST API"), "ENTRY", "Ho Chi Minh City",
    ),
    EvalQuerySpec(
        "Q-JOB-024", "JOB_SEARCH", "held_out", "generalist_intern",
        "mid python3 java sql rest apis junit postgresql backend",
        ("Python", "SQL", "REST API"), "MID", None,
    ),
    EvalQuerySpec(
        "Q-PRO-022", "PROFILE_SEARCH", "calibration", "generalist_intern",
        "java python3 sql git rest apis computer science intern",
        ("Java", "Python", "SQL"), "ENTRY", None,
    ),
    EvalQuerySpec(
        "Q-PRO-023", "PROFILE_SEARCH", "held_out", "generalist_intern",
        "entry java py html5 css3 git rest api docker junior developer",
        ("Java", "Git", "REST API"), "ENTRY", None,
    ),
    EvalQuerySpec(
        "Q-PRO-024", "PROFILE_SEARCH", "held_out", "generalist_intern",
        "entry python sql git rest api linux junit developer",
        ("Python", "SQL", "Git"), "ENTRY", None,
    ),
)


def validate_eval_queries() -> None:
    """Validate uniqueness, hygiene, enum membership, split balance, and task balance."""
    seen: set[str] = set()
    split_counts = {"calibration": 0, "held_out": 0}
    task_counts = {"JOB_SEARCH": 0, "PROFILE_SEARCH": 0}
    arch_counts: dict[str, int] = {}

    for q in EVAL_QUERIES:
        if not is_safe_trimmed_string(q.query_id, max_len=32):
            raise ValueError(f"Invalid query_id: {q.query_id!r}")
        if q.query_id in seen:
            raise ValueError(f"Duplicate query_id: {q.query_id}")
        seen.add(q.query_id)
        if q.task_type not in task_counts:
            raise ValueError(f"Invalid task_type: {q.task_type}")
        if q.split not in split_counts:
            raise ValueError(f"Invalid split: {q.split}")
        if q.target_archetype not in VALID_ARCHETYPE_CODES:
            raise ValueError(f"Invalid target_archetype: {q.target_archetype}")
        if q.experience_band is not None and q.experience_band not in VALID_EXPERIENCE_BANDS:
            raise ValueError(f"Invalid experience_band: {q.experience_band}")
        if q.location is not None and q.location not in VALID_LOCATIONS:
            raise ValueError(f"Invalid location: {q.location}")
        if not is_safe_trimmed_string(q.query_text, max_len=256):
            raise ValueError(f"Invalid query_text on {q.query_id}")
        validate_synthetic_text(q.query_text)
        if q.location is not None:
            validate_synthetic_text(q.location)
        if not q.required_skills or len(set(q.required_skills)) != len(q.required_skills):
            raise ValueError(f"required_skills must be non-empty and unique on {q.query_id}")
        for skill in q.required_skills:
            if not is_safe_trimmed_string(skill, max_len=64):
                raise ValueError(f"Invalid skill label {skill!r} on {q.query_id}")

        split_counts[q.split] += 1
        task_counts[q.task_type] += 1
        arch_counts[q.target_archetype] = arch_counts.get(q.target_archetype, 0) + 1

    if split_counts["calibration"] != 16 or split_counts["held_out"] != 32:
        raise ValueError(f"Unexpected split balance: {split_counts}")
    if task_counts["JOB_SEARCH"] != 24 or task_counts["PROFILE_SEARCH"] != 24:
        raise ValueError(f"Unexpected task balance: {task_counts}")
    if set(arch_counts.keys()) != VALID_ARCHETYPE_CODES:
        raise ValueError("Queries must cover all 8 archetypes")
