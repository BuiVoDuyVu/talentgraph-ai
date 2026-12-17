"""Fail-closed synthetic data hygiene, zero-PII, and fairness-isolation checks."""

from __future__ import annotations

import re
from typing import Final, Iterable

SYNTHETIC_LOGIN_RE: Final[re.Pattern[str]] = re.compile(
    r"^[a-z0-9][a-z0-9._-]{2,63}@[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.invalid\Z"
)

# Bounded quantifiers matching PiiRedactor.java:22 without trailing \b bypass.
EMAIL_RE: Final[re.Pattern[str]] = re.compile(
    r"(?<![A-Za-z0-9._%+-])[A-Za-z0-9._%+-]{1,64}@([A-Za-z0-9.-]{1,253}\.[A-Za-z]{2,24})"
)

# Broad international/VN/SG/US phone pattern matching PiiRedactor.java:26 (checked for >= 8 ASCII digits).
PHONE_RE: Final[re.Pattern[str]] = re.compile(
    r"(?<![A-Za-z0-9])(?:\+\d{8,15}|(?:\+?\d{1,3}[\s.-]?)?(?:\(\d{2,4}\)[\s.-]?|\d{2,4}[\s.-])\d{3,4}[\s.-]?\d{3,4})(?!\d)"
)

# Matches PiiRedactor.java:28 (SSN / 9-12 digit national ID sequences).
ID_NUMBER_RE: Final[re.Pattern[str]] = re.compile(
    r"(?<![A-Za-z0-9])(?:\d{3}-\d{2}-\d{4}|\d{9,12})(?!\d)"
)

# Matches PiiRedactor.java:32 plus GitHub fine-grained PAT and case-insensitive PEM headers.
SECRET_TOKEN_RE: Final[re.Pattern[str]] = re.compile(
    r"(?:\bsk-[A-Za-z0-9_-]{16,128}\b"
    r"|\bgh[pousr]_[A-Za-z0-9]{20,128}\b"
    r"|\bgithub_pat_[A-Za-z0-9_]{20,255}\b"
    r"|\b(?:AKIA|ASIA)[A-Z0-9]{16}\b"
    r"|(?i:\bBearer\s+[A-Za-z0-9._-]{16,256})"
    r"|(?i:-----BEGIN [A-Z0-9 ]+PRIVATE KEY-----))"
)

FAIRNESS_COHORT_TOKENS: Final[tuple[str, ...]] = (
    "cohort_en_standard",
    "cohort_vi_diacritics",
    "cohort_bilingual_vi_en",
    "cohort_concise_style",
)


def _ascii_digit_count(value: str) -> int:
    return sum(1 for ch in value if "0" <= ch <= "9")


def validate_synthetic_login(login: str) -> None:
    """Require lowercase synthetic email login under reserved RFC 2606 .invalid TLD."""
    if not isinstance(login, str) or SYNTHETIC_LOGIN_RE.fullmatch(login) is None:
        raise ValueError(f"Login violates synthetic .invalid policy: {login!r}")


def validate_synthetic_text(text: str, *, allow_synthetic_email: bool = False) -> None:
    """Reject non-.invalid emails, international phones, ID numbers, secrets, and leaked cohorts."""
    if not isinstance(text, str):
        raise ValueError("Text payload must be a string")

    for match in EMAIL_RE.finditer(text):
        domain = match.group(1).lower()
        if not (allow_synthetic_email and domain.endswith(".invalid")):
            raise ValueError(f"Disallowed email address detected in synthetic text: domain={domain}")

    for match in PHONE_RE.finditer(text):
        if _ascii_digit_count(match.group(0)) >= 8:
            raise ValueError("Phone-like digit sequence detected in synthetic text")

    if ID_NUMBER_RE.search(text):
        raise ValueError("ID-number-like digit sequence detected in synthetic text")

    if SECRET_TOKEN_RE.search(text):
        raise ValueError("Credential or secret-like pattern detected in synthetic text")

    lowered = text.lower()
    for cohort in FAIRNESS_COHORT_TOKENS:
        if cohort in lowered:
            raise ValueError(f"Fairness sidecar token leaked into retrieval payload: {cohort}")


def validate_record_strings(values: Iterable[str], *, allow_synthetic_email: bool = False) -> None:
    """Validate every string value in a generated retrieval payload."""
    for value in values:
        validate_synthetic_text(value, allow_synthetic_email=allow_synthetic_email)
