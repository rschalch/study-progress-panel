# Progress panel plugin (work in progress)

Data preparation guide: `DATA-FORMAT.md`.

Install on any machine: Settings > Plugins > gear > Install Plugin from Disk > pick the zip in `dist/`. Needs PyCharm build 263 or newer (`since-build` 263).

Build (Gradle 9 or newer, run with Java 17 or newer): `cd plugin && gradle buildPlugin`. Set `localIdePath` and the Java 25 path in your own `~/.gradle/gradle.properties` (see `plugin/gradle.properties`).

Goal: a PyCharm tool window that shows study progress, loaded from any directory, in several formats,
and delivered as a `.zip` that installs offline ("Install Plugin from Disk") on another machine.

## Status

| Step | State |
|---|---|
| 1. Data model, loaders and report (Python prototype in `prototype/`) | done, 12 tests; now the reference for the Java code |
| 2. Plugin project (`plugin/`, Java, Gradle, built against the local PyCharm) | done |
| 3. Reader in Java (`plugin/src/main/java/study/progresspanel/data/`) | done, 31 tests; same result as the Python prototype on the real question bank |
| 4. Tool window (`ProgressPanel.java`): choose folder, subject map, reload, Help window, levels (Junior to Specialist) in general and by subject, tables with bars | installed and running in PyCharm (0.1.1 seen by the user) |
| 5. Zip for offline install: `dist/study-progress-panel-0.1.0.zip` (38 KB, no libraries, no personal data) | built; not installed yet |

## Data rules

- Any directory, scanned recursively; hidden folders are skipped.
- Formats: Markdown tables, CSV, TSV, JSON (list, `{"records": [...]}` or `{"Subject": [...]}`), JSONL.
- A table or file needs a result column. Header names are matched in Portuguese and English
  (`prototype/progress_data/loaders.py`, `ALIASES`).
- Result words are mapped to: right, right_with_note, partial, wrong, forgot, unknown (`model.py`).
  Anything not mapped stays `unknown` and is listed in the report; nothing is guessed.
- Dates must be `YYYY-MM-DD`; otherwise the row is counted but left out of the monthly table.
- `--subject-map file.json` merges different subject names into one (see `subject_map.example.json`).
- The report shows counts and sample sizes, never a made-up score.

## Run

    cd prototype
    python3 -m progress_data <directory> --html report.html --json summary.json [--subject-map map.json]
    python3 -m unittest discover -s tests -t .

Standard library only. The zip will carry no personal data: the data stays in the folder you point to.

## Keeping Java and Python in step

The Python prototype is the reference. After changing a reader, run both on the same folder and compare:

    python3 -m progress_data <folder> --json py.json
    <PyCharm jbr>/bin/java -cp plugin/build/classes/java/main study.progresspanel.data.Cli <folder> > java.json

(`DATA-FORMAT.md` is checked by a test in both.)

## Levels (0.2.0)

The panel estimates Junior, Mid-Senior, Senior or Specialist in general and per subject, from answers that carry a `level` tag.
See "Levels" in `DATA-FORMAT.md` for the rules, which can be changed with a JSON file. Only the Java plugin computes levels;
the Python prototype ignores the `level` column.
