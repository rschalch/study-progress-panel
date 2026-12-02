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
| `level` | no | `difficulty`, `dificuldade`, `level`, `nivel`, `nível`, `seniority`, `tier` | Difficulty of the question: junior, mid-senior, senior or specialist. Needed to place a level (see Levels). |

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

## Levels (Java panel)

The panel can estimate a level in general and per subject: **Junior, Mid-Senior, Senior or Specialist**. It is an estimate
from the data in your folder, using the rules below. It is not an official assessment.

**It needs a difficulty for each answer.** Right answers to easy questions do not make anyone Senior, so every row that
should count needs a `level` value: `junior`, `mid-senior`, `senior` or `specialist` (also accepted, ignoring case:
`júnior`, `jr`, `mid`, `pleno`, `intermediate`, `sênior`, `sr`, `especialista`, `expert`, `staff`, `principal`).
Rows with no level, or with a word not in this list, are still counted in the result tables but never used to place a level.
Nothing is guessed.

**A separate level file.** If the files that hold your answers have no level column and you do not want to edit them,
keep the levels in another file in the same folder: a table with an `id` column and a `level` column and **no** result
column (a table that has a result column is a list of answers, never a level file). Markdown tables, CSV and TSV work.
The panel matches the file to your answers by `id`:

```
| ID | Level  | Why                   |
|----|--------|-----------------------|
| D1 | junior | basic idea            |
| H-P5 | senior | connection pool failure |
```

A level written on the answer itself wins over the file. Each `id` must be unique in the folder (if two answers share an
`id`, both get the same level). An `id` that is not in the file stays without a level, and a level word the panel does not
recognise is ignored, not guessed.

**Default rules**

- Each answer gives points: `right` 1, `right_with_note` 0.75, `partial` 0.5, `forgot` 0.25, `wrong` 0.
  Results the reader does not recognise (`unknown`) are left out.
- A level is **reached** when at least **5** answers carry its tag and the score on them is **70%** or more,
  **and every level below it is reached too**. A strong Senior score does not count if Mid-Senior is not reached.
- The level shown is the highest level reached. With too few answers at Junior the panel says "not enough data".

**What the panel shows to evolve:** for the next level, the score you have against the score needed, how many answers
you still need, about how many more right answers would be enough, and the questions you got wrong, forgot or answered
partly (the `missing` text is shown when your data has it), starting with the next level.

**Change the rules** with a small JSON file ("Level rules..." in the gear menu of the panel). Every key is optional:

    {"pass_score": 0.8, "min_answers_per_tier": 3, "points": {"partial": 0.4}}

`pass_score` must be above 0 and below 1. `points` accepts only the result names above, each between 0 and 1.

The Python prototype ignores `level`; only the plugin computes levels.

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

## Plan of fixed questions (catalog)

A Markdown table with the columns `Nº`, `ID`, `Nível` (level) and `Matéria` (subject) is a **catalog**: each row is one fixed question of a plan. `Pergunta` (question text) and `Refeitas` (IDs of later tries at the same question, comma separated, the last is the latest) are optional. A catalog has no result column, so it is never read as answers; it is also still a level file (ID to level).

When the folder has a catalog the panel shows a **Path** tab, computed like this:

- Answers are matched to a catalog row by `ID`. The latest attempt is the last of the row's `ID` and its `Refeitas` that has an answer in the folder; if an ID appears twice in the data, the last one read wins.
- A question counts when that attempt is `right` or `right_with_note`. `partial`, `wrong`, `forgot` and `unknown` do not count. Answers whose ID is not in the catalog (for example step-back questions) add nothing.
- A subject completes a level when every question of that level counts and every level below it is complete (a level with no rows is not complete). The overall level is the lowest level that every subject completed.
- The tabs Level, Plan and Levels by subject, which count answers by a different rule, are shown only when there is no catalog.

`PathCli <folder>` (class `study.progresspanel.data.PathCli`) prints the same numbers as text.
