from html import escape

from .model import RESULT_CATEGORIES

COLORS = {
    "right": "#2e9e5b", "right_with_note": "#8fcf6a", "partial": "#e0b43a",
    "wrong": "#d9534f", "forgot": "#9b7bd1", "unknown": "#8a8f98",
}


def _bar(counts):
    total = counts["total"] or 1
    parts = []
    for category in RESULT_CATEGORIES:
        n = counts[category]
        if n:
            width = 100 * n / total
            parts.append(
                f'<span style="width:{width:.1f}%;background:{COLORS[category]}" '
                f'title="{category}: {n}"></span>'
            )
    return '<div class="bar">' + "".join(parts) + "</div>"


def _table(title, rows):
    head = "".join(f"<th>{c}</th>" for c in RESULT_CATEGORIES)
    body = ""
    for name, counts in rows.items():
        cells = "".join(f"<td>{counts[c]}</td>" for c in RESULT_CATEGORIES)
        body += f"<tr><td>{escape(name)}</td><td>{counts['total']}</td>{cells}<td>{_bar(counts)}</td></tr>"
    return f"<h2>{escape(title)}</h2><table><tr><th></th><th>n</th>{head}<th></th></tr>{body}</table>"


def render(summary):
    legend = "".join(
        f'<span class="key"><i style="background:{COLORS[c]}"></i>{c}</span>' for c in RESULT_CATEGORIES
    )
    notes = []
    if summary["undated_records"]:
        notes.append(f"{summary['undated_records']} records have no date and are left out of the monthly table.")
    if summary["unmapped_results"]:
        notes.append("Results not mapped (shown as unknown): " + ", ".join(map(escape, summary["unmapped_results"])))
    for error in summary["errors"]:
        notes.append("Could not read: " + escape(error))
    notes_html = "".join(f"<p class=note>{n}</p>" for n in notes)
    return f"""<style>
body {{ font-family: var(--font, system-ui); color: var(--foreground, #222); }}
table {{ border-collapse: collapse; width: 100%; margin-bottom: 1.2em; }}
th, td {{ padding: 4px 8px; border-bottom: 1px solid var(--border, #ccc); text-align: left; }}
.bar {{ display: flex; height: 12px; width: 160px; background: var(--card, #eee); }}
.bar span {{ display: block; height: 100%; }}
.key {{ margin-right: 12px; }} .key i {{ display: inline-block; width: 10px; height: 10px; margin-right: 4px; }}
.note {{ color: var(--muted-foreground, #666); }}
</style>
<h1>Study progress</h1>
<p>{summary['total_records']} answers counted. These are counts, not grades: the official score comes only from a measurement session.</p>
<p>{legend}</p>
{_table("Overall", {"all subjects": summary["overall"]})}
{_table("By subject", summary["by_subject"])}
{_table("By month (dated answers only)", summary["by_month"])}
{notes_html}
"""
