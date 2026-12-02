import argparse
import json
from pathlib import Path

from . import build_summary, load_directory
from .html_report import render


def main():
    parser = argparse.ArgumentParser(description="Summarise study-progress files found in a directory.")
    parser.add_argument("directory", help="folder to scan (any depth)")
    parser.add_argument("--subject-map", help="JSON file {name in files: name to show}")
    parser.add_argument("--json", dest="json_out", help="write the summary as JSON to this file")
    parser.add_argument("--html", dest="html_out", help="write an HTML report to this file")
    args = parser.parse_args()
    subject_map = json.loads(Path(args.subject_map).read_text(encoding="utf-8")) if args.subject_map else None
    records, errors = load_directory(args.directory, subject_map)
    summary = build_summary(records, errors)
    if args.json_out:
        Path(args.json_out).write_text(json.dumps(summary, indent=2, ensure_ascii=False), encoding="utf-8")
    if args.html_out:
        Path(args.html_out).write_text(render(summary), encoding="utf-8")
    print(f"records={summary['total_records']} subjects={len(summary['by_subject'])} errors={len(errors)}")


if __name__ == "__main__":
    main()
