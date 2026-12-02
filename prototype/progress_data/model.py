from dataclasses import dataclass, asdict

from .contract import RESULT_CATEGORIES, RESULT_WORDS


def normalize_result(raw):
    """Map a free-text result to one of RESULT_CATEGORIES (never guesses: unmapped is "unknown")."""
    text = (raw or "").strip().lower()
    for category, prefixes in RESULT_WORDS:
        if any(text.startswith(p) for p in prefixes):
            return category
    return "unknown"


@dataclass
class Record:
    subject: str
    section: str
    id: str
    date: str  # YYYY-MM-DD or "" when the source has no date
    question: str
    result_raw: str
    result: str
    answer: str
    missing: str
    source: str

    def to_dict(self):
        return asdict(self)
