from collections import Counter, defaultdict

from .model import RESULT_CATEGORIES


def _empty():
    return {category: 0 for category in RESULT_CATEGORIES}


def build_summary(records, errors=()):
    """Counts only: no score is invented. Every number comes with its sample size."""
    by_subject = defaultdict(_empty)
    by_month = defaultdict(_empty)
    overall = _empty()
    unmapped = Counter()
    undated = 0
    for record in records:
        by_subject[record.subject][record.result] += 1
        overall[record.result] += 1
        if record.date:
            by_month[record.date[:7]][record.result] += 1
        else:
            undated += 1
        if record.result == "unknown":
            unmapped[record.result_raw] += 1

    def with_total(counts):
        return {**counts, "total": sum(counts.values())}

    return {
        "total_records": len(records),
        "undated_records": undated,
        "overall": with_total(overall),
        "by_subject": {k: with_total(v) for k, v in sorted(by_subject.items())},
        "by_month": {k: with_total(v) for k, v in sorted(by_month.items())},
        "unmapped_results": dict(unmapped),
        "errors": list(errors),
    }
