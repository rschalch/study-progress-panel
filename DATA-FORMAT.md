# Preparing data for the progress panel

The panel counts how your answers went, by subject and over time. It reads **any folder** you point it to,
at any depth, and tries every file it understands. This page says what the data must contain and how to prepare it.

## The one rule

Each row is **one answer or exercise** and needs a **result**. Everything else is optional.

| Field | Required | Accepted column names | Meaning |
|---|---|---|---|
| `result` | yes | `outcome`, `result`, `resultado`, `score`, `status` | Outcome of one answer or exercise (right, partial, wrong, forgot ...). |
| `subject` | no | `area`, `materia`, `matéria`, `subject`, `topic` | Subject the row belongs to. If missing, the section heading or a 'Subject: ...' question prefix is used. |
| `date` | no | `data`, `date`, `day`, `dia` | Day of the answer, as YYYY-MM-DD (Excel date cells also work). Rows without a valid date are counted but left out of the timeline. |
| `id` | no | `code`, `codigo`, `código`, `id` | Short code of the question or exercise. |
| `question` | no | `exercise`, `exercício`, `item`, `pergunta`, `question` | The question or exercise text. |
| `answer` | no | `answer`, `his answer`, `resposta`, `resposta dele` | What was answered. |
| `missing` | no | `faltou`, `gap`, `missing`, `note`, `notes` | What was missing or wrong. |

Column names are matched ignoring upper and lower case, in Portuguese or English. A column with another name
is ignored. To use a different name, rename the column; there is no mapping setting for column names yet.

## Result words

The result text is matched at its **start**, in lowercase. The first rule that matches wins.

| Category | Starts with |
|---|---|
| `forgot` | esquec, forgot |
| `right_with_note` | acerto com, right with, correct with, pass with |
| `right` | acerto, right, correct, pass, ok |
| `partial` | parcial, partial |
| `wrong` | erro, wrong, fail, incorrect, não soube, nao soube, dont know, don't know |
| `unknown` | anything else |

Nothing is guessed: an unmapped word stays `unknown` and the report lists it, so you can rename it in the source.

## Accepted sources

| Source | Notes |
|---|---|
| Markdown (`.md`) | Every table with a result column is read. The `## heading` above a table is its section. A heading like `## Diagnostic · Django` gives the subject `Django`. Use `\|` for a pipe inside a cell. |
| CSV (`.csv`), TSV (`.tsv`) | First row is the header. UTF-8, with or without BOM. |
| JSON (`.json`) | A list of objects; or `{"records": [...]}` (also `items`, `data`); or `{"Subject name": [...], ...}`, where the keys are the subjects. |
| JSON Lines (`.jsonl`, `.ndjson`) | One object per line. |
| Excel (`.xlsx`) | Every sheet is read. A sheet without a result column is skipped. Date cells and dates typed as text both work. Old `.xls` is not supported: save it as `.xlsx`. |
| Other files (`.txt`, `.dat`, no extension) | The reader tries JSON, JSON Lines, Markdown, TSV and CSV in this order and uses the first that finds rows. Binary files and files over 5 MB are skipped silently. |

Not supported yet: YAML, Google Sheets links, databases. Export to CSV or JSON first.

## Rules the reader follows

- Hidden folders and files that start with a dot are skipped.
- A file that cannot be read is reported as an error line; the other files still load.
- A date must be `YYYY-MM-DD` (or an Excel date). Any other text is dropped, not guessed: the row still counts in the
  totals but not in the monthly table.
- If a row has no `subject`, the section heading is used; if that has none, a question that starts with
  `Name: ...` (for example `Python: list vs generator`) gives the subject `Name`; otherwise it is `(no subject)`.
- Different names for the same subject (`Python` and `python basics`) can be merged with a subject map:
  a small JSON file such as `{"python basics": "Python"}` (see `prototype/subject_map.example.json`).
- The report shows counts and sample sizes. It never turns them into a grade.

## Minimal examples

CSV:

    date,subject,question,result
    2026-12-01,PostgreSQL,WHERE vs HAVING,partial

JSON:

    [{"date": "2026-12-01", "subject": "PostgreSQL", "question": "WHERE vs HAVING", "result": "partial"}]

Markdown:

    | ID | Date | Question | Result |
    |---|---|---|---|
    | E1 | 2026-12-01 | PostgreSQL: WHERE vs HAVING | partial |

## Check your folder

    cd prototype
    python3 -m progress_data <your-folder> --html report.html

The command prints how many records it found and lists unreadable files and unmapped result words.
