package study.progresspanel.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/** Reads every supported file under a folder. Mirrors load_directory in the Python prototype. */
public final class DirectoryLoader {
    private DirectoryLoader() {}

    /** catalog: the slots of every plan of fixed questions found (see Catalog); empty when there is none. */
    public record Result(List<ProgressRecord> records, List<String> errors, List<Catalog.Slot> catalog) {
        public Result(List<ProgressRecord> records, List<String> errors) {
            this(records, errors, List.of());
        }
    }

    private interface Reader {
        List<ProgressRecord> read(Path path) throws Exception;
    }

    private static final Map<String, Reader> READERS = Map.of(
            ".md", Readers::markdown, ".markdown", Readers::markdown,
            ".csv", Readers::csv, ".tsv", Readers::tsv,
            ".json", Readers::json, ".jsonl", Readers::jsonLines, ".ndjson", Readers::jsonLines,
            ".xlsx", Readers::xlsx);

    public static final Set<String> SNIFF_EXTENSIONS = Set.of("", ".txt", ".dat", ".data");

    public static Result load(Path root, Map<String, String> subjectMap) {
        List<ProgressRecord> records = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        Map<String, String> levelsById = new java.util.HashMap<>();
        List<Catalog.Slot> catalog = new ArrayList<>();
        if (root == null || !Files.isDirectory(root)) {
            errors.add("not a directory: " + root);
            return new Result(records, errors);
        }
        Map<String, String> lookup = new java.util.HashMap<>();
        if (subjectMap != null) {
            subjectMap.forEach((key, value) -> lookup.put(key.strip().toLowerCase(Locale.ROOT), value));
        }
        List<Path> files;
        try (Stream<Path> walk = Files.walk(root)) {
            files = walk.filter(Files::isRegularFile).sorted().toList();
        } catch (IOException e) {
            errors.add(root + ": " + e.getClass().getSimpleName() + ": " + e.getMessage());
            return new Result(records, errors);
        }
        for (Path path : files) {
            boolean hidden = false;
            for (Path part : root.relativize(path)) {
                if (part.toString().startsWith(".")) {
                    hidden = true;
                    break;
                }
            }
            if (hidden) {
                continue;
            }
            String name = path.getFileName().toString();
            int dot = name.lastIndexOf('.');
            String suffix = dot > 0 ? name.substring(dot).toLowerCase(Locale.ROOT) : "";
            Reader reader = READERS.get(suffix);
            if (reader == null && SNIFF_EXTENSIONS.contains(suffix)) {
                reader = Readers::sniff;
            }
            if (reader == null) {
                continue;
            }
            try {
                for (ProgressRecord record : reader.read(path)) {
                    String shown = lookup.get(record.subject().toLowerCase(Locale.ROOT));
                    records.add(shown == null ? record : record.withSubject(shown));
                }
                levelsById.putAll(readLevels(path, suffix));
                if (suffix.equals(".md") || suffix.equals(".markdown")) {
                    catalog.addAll(Catalog.markdown(path));
                }
            } catch (Exception e) {
                errors.add(path + ": " + e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }
        // A level file gives the level to answers that have none of their own (the answer's own level column wins).
        for (int i = 0; i < records.size(); i++) {
            ProgressRecord record = records.get(i);
            String level = levelsById.get(record.id());
            if (record.level().isEmpty() && !record.id().isEmpty() && level != null) {
                records.set(i, record.withLevel(level));
            }
        }
        return new Result(records, errors, catalog);
    }

    /** id -> level from a level file (see Readers.collectLevels); only tables can hold one. */
    private static Map<String, String> readLevels(Path path, String suffix) throws IOException {
        return switch (suffix) {
            case ".md", ".markdown" -> Readers.markdownLevels(path);
            case ".csv" -> Readers.csvLevels(path);
            case ".tsv" -> Readers.tsvLevels(path);
            default -> Map.of();
        };
    }

    /** Reads a subject map file: a JSON object {"name in files": "name to show"}. */
    public static Map<String, String> readSubjectMap(Path file) throws IOException {
        Object data = MiniJson.parse(Files.readString(file));
        Map<String, String> map = new java.util.LinkedHashMap<>();
        if (data instanceof Map<?, ?> raw) {
            raw.forEach((k, v) -> map.put(k.toString(), String.valueOf(v)));
        } else {
            throw new IllegalArgumentException("a subject map must be a JSON object");
        }
        return map;
    }
}
