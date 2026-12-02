"""The data contract: what the panel needs from a source, and the names it accepts.

One place defines it, so the loaders, the validator and the documentation cannot drift apart.
"""

# field -> (required, description, accepted header names in lowercase)
FIELDS = {
    "result": (True, "Outcome of one answer or exercise (right, partial, wrong, forgot ...).",
               {"result", "resultado", "outcome", "status", "score"}),
    "subject": (False, "Subject the row belongs to. If missing, the section heading or a 'Subject: ...' question prefix is used.",
                {"subject", "materia", "mat\u00e9ria", "topic", "area"}),
    "date": (False, "Day of the answer, as YYYY-MM-DD (Excel date cells also work). Rows without a valid date are counted but left out of the timeline.",
             {"date", "data", "day", "dia"}),
    "id": (False, "Short code of the question or exercise.", {"id", "code", "codigo", "c\u00f3digo"}),
    "question": (False, "The question or exercise text.",
                 {"question", "pergunta", "item", "exercise", "exerc\u00edcio"}),
    "answer": (False, "What was answered.", {"answer", "resposta", "resposta dele", "his answer"}),
    "missing": (False, "What was missing or wrong.", {"missing", "faltou", "notes", "note", "gap"}),
}

ALIASES = {field: names for field, (_, _, names) in FIELDS.items()}
REQUIRED = tuple(field for field, (required, _, _) in FIELDS.items() if required)

# Result words, lowercase, matched at the start of the text. First match wins.
RESULT_WORDS = (
    ("forgot", ("esquec", "forgot")),
    ("right_with_note", ("acerto com", "right with", "correct with", "pass with")),
    ("right", ("acerto", "right", "correct", "pass", "ok")),
    ("partial", ("parcial", "partial")),
    ("wrong", ("erro", "wrong", "fail", "incorrect", "n\u00e3o soube", "nao soube", "dont know", "don't know")),
)
RESULT_CATEGORIES = ("right", "right_with_note", "partial", "wrong", "forgot", "unknown")


def contract_markdown():
    """The field table as Markdown (used in the documentation and checked by a test)."""
    lines = ["| Field | Required | Accepted column names | Meaning |", "|---|---|---|---|"]
    for field, (required, description, names) in FIELDS.items():
        lines.append(f"| `{field}` | {'yes' if required else 'no'} | {', '.join(f'`{n}`' for n in sorted(names))} | {description} |")
    return "\n".join(lines)
