import json
import shutil
import tempfile
import unittest
from pathlib import Path

from progress_data import build_summary, load_directory, normalize_result

DATA = Path(__file__).parent / "data"

MD = """# Notes

## Diagnostic \u00b7 Django

| ID | Pergunta | Resultado | Resposta dele | Faltou |
|---|---|---|---|---|
| D1 | what is a view | acerto | "a function" | |
| D2 | what is `a \\| b` | erro | | the pipe |

## Practice (no dates)

| ID | Data | Pergunta | Resultado |
|---|---|---|---|
| E1 | 2026-11-30 | Python: list vs generator | acerto com ressalva |
| E2 | 2026-12-01 | SQL: WHERE vs HAVING | esqueceu |
| E3 | not-a-date | Docker: image vs container | something odd |
"""

CSV = "date,subject,question,result\n2026-10-05,AWS,what is S3,right\n2026-11-02,AWS,what is IAM,partial\n"
TSV = "Date\tSubject\tQuestion\tOutcome\n2026-11-03\tFastAPI\tPydantic\twrong\n"
JSON_LIST = [{"Date": "2026-11-04", "Subject": "Algorithms", "Result": "Right", "Question": "O(n log n)"}]
JSON_BY_SUBJECT = {"System Design": [{"result": "partial", "question": "load balancer", "date": "2026-11-05"}]}
JSONL = '{"subject":"PostgreSQL","result":"fail","date":"2026-12-01"}\n{"subject":"PostgreSQL","result":"pass"}\n'


class LoaderTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)
        (self.root / "deep" / "er").mkdir(parents=True)
        (self.root / ".hidden").mkdir()
        (self.root / "bank.md").write_text(MD, encoding="utf-8")
        (self.root / "deep" / "a.csv").write_text(CSV, encoding="utf-8")
        (self.root / "deep" / "er" / "b.tsv").write_text(TSV, encoding="utf-8")
        (self.root / "c.json").write_text(json.dumps(JSON_LIST), encoding="utf-8")
        (self.root / "d.json").write_text(json.dumps(JSON_BY_SUBJECT), encoding="utf-8")
        (self.root / "e.jsonl").write_text(JSONL, encoding="utf-8")
        (self.root / "broken.json").write_text("{not json", encoding="utf-8")
        (self.root / "notes.txt").write_text("ignored", encoding="utf-8")
        (self.root / ".hidden" / "x.csv").write_text(CSV, encoding="utf-8")

    def tearDown(self):
        self.tmp.cleanup()

    def test_all_formats_load_and_broken_file_is_reported(self):
        records, errors = load_directory(self.root)
        self.assertEqual(len(records), 5 + 2 + 1 + 1 + 1 + 2)  # md, csv, tsv, json, json, jsonl
        self.assertEqual(len(errors), 1)
        self.assertIn("broken.json", errors[0])

    def test_hidden_folder_is_skipped(self):
        records, _ = load_directory(self.root)
        self.assertEqual(sum(1 for r in records if r.source.endswith("x.csv")), 0)

    def test_subjects(self):
        records, _ = load_directory(self.root)
        subjects = {r.subject for r in records}
        for name in ("Django", "Python", "SQL", "Docker", "AWS", "FastAPI", "Algorithms", "System Design", "PostgreSQL"):
            self.assertIn(name, subjects)

    def test_markdown_escaped_pipe_and_columns(self):
        records, _ = load_directory(self.root)
        d2 = next(r for r in records if r.id == "D2")
        self.assertEqual(d2.question, "what is `a | b`")
        self.assertEqual(d2.missing, "the pipe")
        self.assertEqual(d2.result, "wrong")

    def test_result_categories(self):
        for raw, expected in [
            ("acerto", "right"), ("acerto com ressalva", "right_with_note"), ("Right", "right"),
            ("parcial", "partial"), ("erro", "wrong"), ("fail", "wrong"), ("esqueceu", "forgot"),
            ("something odd", "unknown"), ("", "unknown"),
        ]:
            self.assertEqual(normalize_result(raw), expected, raw)

    def test_bad_date_is_dropped_not_guessed(self):
        records, _ = load_directory(self.root)
        e3 = next(r for r in records if r.id == "E3")
        self.assertEqual(e3.date, "")

    def test_summary_counts_and_unmapped(self):
        records, errors = load_directory(self.root)
        summary = build_summary(records, errors)
        self.assertEqual(summary["total_records"], len(records))
        self.assertEqual(summary["overall"]["total"], len(records))
        self.assertEqual(summary["unmapped_results"], {"something odd": 1})
        self.assertEqual(sum(m["total"] for m in summary["by_month"].values()) + summary["undated_records"], len(records))
        self.assertEqual(summary["by_subject"]["AWS"]["right"], 1)
        self.assertEqual(summary["by_subject"]["AWS"]["partial"], 1)

    def test_subject_map_merges_names_case_insensitively(self):
        records, _ = load_directory(self.root, {"aws": "Cloud", "fastapi": "Web"})
        subjects = {r.subject for r in records}
        self.assertIn("Cloud", subjects)
        self.assertIn("Web", subjects)
        self.assertNotIn("AWS", subjects)

    def test_xlsx_from_a_real_excel_file(self):
        shutil.copy(DATA / "sample.xlsx", self.root / "book.xlsx")
        records, errors = load_directory(self.root)
        mine = [r for r in records if r.source.endswith("book.xlsx")]
        self.assertEqual(len(errors), 1)
        self.assertIn("broken.json", errors[0])
        self.assertEqual(len(mine), 4)  # the "Notes" sheet has no result column and is skipped
        by_q = {r.question: r for r in mine}
        self.assertEqual(by_q["what is a pod"].date, "2026-11-10")  # a real Excel date cell
        self.assertEqual(by_q["what is state"].date, "2026-11-15")  # a date typed as text
        self.assertEqual(by_q["what is a module"].date, "")
        self.assertEqual(by_q["what is a module"].result, "forgot")
        self.assertEqual({r.subject for r in mine}, {"Kubernetes", "Terraform"})

    def test_unknown_extensions_are_sniffed(self):
        (self.root / "as_csv.txt").write_text(CSV.replace("AWS", "Cloud9"), encoding="utf-8")
        (self.root / "as_json.dat").write_text(json.dumps(JSON_LIST).replace("Algorithms", "Maths"), encoding="utf-8")
        (self.root / "no_extension").write_text(JSONL.replace("PostgreSQL", "Redis"), encoding="utf-8")
        (self.root / "binary.dat").write_bytes(bytes(range(256)) * 4)
        (self.root / "random.txt").write_text("just some words\nnothing to read here\n", encoding="utf-8")
        records, errors = load_directory(self.root)
        subjects = {r.subject for r in records}
        self.assertTrue({"Cloud9", "Maths", "Redis"} <= subjects)
        self.assertEqual(len(errors), 1)  # only broken.json; the binary and plain text are skipped silently

    def test_missing_directory(self):
        records, errors = load_directory(self.root / "nope")
        self.assertEqual(records, [])
        self.assertEqual(len(errors), 1)


class ContractDocTests(unittest.TestCase):
    def test_doc_lists_every_field_and_alias(self):
        from progress_data.contract import ALIASES
        doc = (Path(__file__).parents[2] / "DATA-FORMAT.md").read_text(encoding="utf-8")
        for field, names in ALIASES.items():
            self.assertIn(f"`{field}`", doc, field)
            for name in names:
                self.assertIn(f"`{name}`", doc, name)


if __name__ == "__main__":
    unittest.main()