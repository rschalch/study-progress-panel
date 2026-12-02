import csv
import datetime
import json
import re
import zipfile
import xml.etree.ElementTree as ET
from pathlib import Path

from .model import Record, normalize_result

from .contract import ALIASES, REQUIRED

DATE_RE = re.compile(r"^\d{4}-\d{2}-\d{2}$")
PREFIX_RE = re.compile(r"^([^:`]{2,30}):\s")


def _field_map(headers):
    """Return {field: column index} for the headers we recognise."""
    mapping = {}
    for index, header in enumerate(headers):
        name = header.strip().lower()
        for field, names in ALIASES.items():
            if name in names and field not in mapping:
                mapping[field] = index
    return mapping


def _clean(value):
    return "" if value is None else str(value).strip()


def _make_record(values, section, source, default_subject):
    """values: dict field -> text. Returns a Record or None when there is no result."""
    result_raw = _clean(values.get("result"))
    if not result_raw:
        return None
    date = values.get("date")
    if isinstance(date, (datetime.datetime, datetime.date)):
        date = date.strftime("%Y-%m-%d")
    date = _clean(date)
    if not DATE_RE.match(date):
        date = ""
    question = _clean(values.get("question"))
    subject = _clean(values.get("subject"))
    if not subject:
        subject = default_subject
        if not subject and question:
            match = PREFIX_RE.match(question)
            subject = match.group(1).strip() if match else ""
    return Record(
        subject=subject or "(no subject)",
        section=section,
        id=_clean(values.get("id")),
        date=date,
        question=question,
        result_raw=result_raw,
        result=normalize_result(result_raw),
        answer=_clean(values.get("answer")),
        missing=_clean(values.get("missing")),
        source=source,
    )


def _split_row(line):
    line = line.strip()
    if line.startswith("|"):
        line = line[1:]
    if line.endswith("|"):
        line = line[:-1]
    cells = re.split(r"(?<!\\)\|", line)
    return [c.replace("\\|", "|").strip() for c in cells]


def _is_separator(cells):
    return all(re.fullmatch(r":?-{2,}:?", c.replace(" ", "")) for c in cells if c) and any(cells)


def load_markdown(path):
    records = []
    section = ""
    lines = Path(path).read_text(encoding="utf-8").splitlines()
    i = 0
    while i < len(lines):
        line = lines[i]
        if line.startswith("#"):
            section = line.lstrip("#").strip()
        elif line.lstrip().startswith("|") and i + 1 < len(lines) and lines[i + 1].lstrip().startswith("|"):
            headers = _split_row(line)
            if _is_separator(_split_row(lines[i + 1])):
                fields = _field_map(headers)
                i += 2
                subject = section.split("\u00b7", 1)[1].strip() if "\u00b7" in section else ""
                while i < len(lines) and lines[i].lstrip().startswith("|"):
                    cells = _split_row(lines[i])
                    if all(r in fields for r in REQUIRED):
                        values = {f: cells[idx] for f, idx in fields.items() if idx < len(cells)}
                        record = _make_record(values, section, str(path), subject)
                        if record:
                            records.append(record)
                    i += 1
                continue
        i += 1
    return records


def _load_delimited(path, delimiter):
    records = []
    with open(path, newline="", encoding="utf-8-sig") as handle:
        reader = csv.reader(handle, delimiter=delimiter)
        rows = list(reader)
    if not rows:
        return records
    fields = _field_map(rows[0])
    if any(r not in fields for r in REQUIRED):
        return records
    for cells in rows[1:]:
        values = {f: cells[idx] for f, idx in fields.items() if idx < len(cells)}
        record = _make_record(values, Path(path).stem, str(path), "")
        if record:
            records.append(record)
    return records


def load_csv(path):
    return _load_delimited(path, ",")


def load_tsv(path):
    return _load_delimited(path, "\t")


def _records_from_json_items(items, source, section, default_subject=""):
    records = []
    for item in items:
        if not isinstance(item, dict):
            continue
        lowered = {str(k).strip().lower(): v for k, v in item.items()}
        values = {}
        for field, names in ALIASES.items():
            for name in names:
                if name in lowered:
                    values[field] = lowered[name]
                    break
        record = _make_record(values, section, source, default_subject)
        if record:
            records.append(record)
    return records


def load_json(path):
    data = json.loads(Path(path).read_text(encoding="utf-8"))
    source, section = str(path), Path(path).stem
    if isinstance(data, list):
        return _records_from_json_items(data, source, section)
    if isinstance(data, dict):
        for key in ("records", "items", "data"):
            if isinstance(data.get(key), list):
                return _records_from_json_items(data[key], source, section)
        # {"Django": [ ... ], "FastAPI": [ ... ]}: the keys are subjects
        records = []
        for key, value in data.items():
            if isinstance(value, list):
                records += _records_from_json_items(value, source, section, key)
        return records
    return []


def load_jsonl(path):
    items = []
    for line in Path(path).read_text(encoding="utf-8").splitlines():
        if line.strip():
            items.append(json.loads(line))
    return _records_from_json_items(items, str(path), Path(path).stem)


# ---------- Excel (.xlsx), read with the standard library only ----------

_NS = {"m": "http://schemas.openxmlformats.org/spreadsheetml/2006/main",
       "r": "http://schemas.openxmlformats.org/officeDocument/2006/relationships",
       "pr": "http://schemas.openxmlformats.org/package/2006/relationships"}


def _column_index(ref):
    letters = re.match(r"[A-Z]+", ref).group(0)
    number = 0
    for ch in letters:
        number = number * 26 + (ord(ch) - 64)
    return number - 1


def _excel_date(serial):
    return datetime.date(1899, 12, 30) + datetime.timedelta(days=int(serial))


def load_xlsx(path):
    records = []
    with zipfile.ZipFile(path) as book:
        shared = []
        if "xl/sharedStrings.xml" in book.namelist():
            root = ET.fromstring(book.read("xl/sharedStrings.xml"))
            for si in root.findall("m:si", _NS):
                shared.append("".join(t.text or "" for t in si.iter("{%s}t" % _NS["m"])))
        workbook = ET.fromstring(book.read("xl/workbook.xml"))
        rels = ET.fromstring(book.read("xl/_rels/workbook.xml.rels"))
        targets = {r.get("Id"): r.get("Target") for r in rels.findall("pr:Relationship", _NS)}
        for sheet in workbook.find("m:sheets", _NS).findall("m:sheet", _NS):
            target = targets[sheet.get("{%s}id" % _NS["r"])].lstrip("/")
            name = target if target.startswith("xl/") else "xl/" + target
            rows = []
            for row in ET.fromstring(book.read(name)).iter("{%s}row" % _NS["m"]):
                cells = {}
                for c in row.findall("m:c", _NS):
                    kind, v = c.get("t"), c.find("m:v", _NS)
                    if kind == "inlineStr":
                        value = "".join(t.text or "" for t in c.iter("{%s}t" % _NS["m"]))
                    elif v is None:
                        continue
                    elif kind == "s":
                        value = shared[int(v.text)]
                    elif kind in ("str", "e", "b"):
                        value = v.text or ""
                    else:
                        value = float(v.text)
                    cells[_column_index(c.get("r"))] = value
                rows.append(cells)
            if not rows:
                continue
            width = max(max(r) for r in rows if r) + 1
            table = [[r.get(i, "") for i in range(width)] for r in rows]
            fields = _field_map([str(h) for h in table[0]])
            if any(r not in fields for r in REQUIRED):
                continue
            for cells in table[1:]:
                values = {f: cells[idx] for f, idx in fields.items() if idx < len(cells)}
                if f_is_serial(values.get("date")):
                    values["date"] = _excel_date(values["date"])
                record = _make_record(values, str(sheet.get("name")), str(path), "")
                if record:
                    records.append(record)
    return records


def f_is_serial(value):
    # Excel stores dates as day counts; 30000 (1982) to 80000 (2119) keeps plain small numbers out.
    return isinstance(value, float) and 30000 <= value <= 80000


# ---------- Unknown files: try each reader in turn ----------

SNIFF_EXTENSIONS = {"", ".txt", ".dat", ".data"}
SNIFF_MAX_BYTES = 5_000_000


def sniff_file(path):
    """Try every reader on a file whose extension says nothing. Returns [] when nothing fits."""
    path = Path(path)
    if path.stat().st_size > SNIFF_MAX_BYTES:
        return []
    try:
        path.read_text(encoding="utf-8")
    except UnicodeDecodeError:
        return []  # binary file: not ours
    for reader in (load_json, load_jsonl, load_markdown, load_tsv, load_csv):
        try:
            found = reader(path)
        except Exception:
            continue
        if found:
            return found
    return []


LOADERS = {
    ".md": load_markdown,
    ".markdown": load_markdown,
    ".csv": load_csv,
    ".tsv": load_tsv,
    ".json": load_json,
    ".jsonl": load_jsonl,
    ".ndjson": load_jsonl,
    ".xlsx": load_xlsx,
}
SUPPORTED_EXTENSIONS = tuple(sorted(LOADERS))


def load_directory(root, subject_map=None):
    """Read every supported file under root (recursive, hidden folders skipped).

    subject_map: optional {name found in the files: name to show}, case-insensitive.
    Returns (records, errors). A broken file adds an error line and never stops the others.
    """
    lookup = {k.strip().lower(): v for k, v in (subject_map or {}).items()}
    records, errors = [], []
    root = Path(root).expanduser()
    if not root.is_dir():
        return records, [f"not a directory: {root}"]
    for path in sorted(root.rglob("*")):
        if not path.is_file() or any(part.startswith(".") for part in path.relative_to(root).parts):
            continue
        suffix = path.suffix.lower()
        loader = LOADERS.get(suffix)
        if loader is None and suffix in SNIFF_EXTENSIONS:
            loader = sniff_file
        if loader is None:
            continue
        try:
            found = loader(path)
            for record in found:
                record.subject = lookup.get(record.subject.lower(), record.subject)
            records += found
        except Exception as error:  # a bad file must not hide the good ones
            errors.append(f"{path}: {type(error).__name__}: {error}")
    return records, errors
