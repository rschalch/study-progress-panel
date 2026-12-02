package study.progresspanel.data;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReadersTest {
    static final String MD = """
            # Notes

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
            """;
    static final String CSV = "date,subject,question,result\n2026-10-05,AWS,what is S3,right\n2026-11-02,AWS,what is IAM,partial\n";
    static final String TSV = "Date\tSubject\tQuestion\tOutcome\n2026-11-03\tFastAPI\tPydantic\twrong\n";
    static final String JSON_LIST = "[{\"Date\": \"2026-11-04\", \"Subject\": \"Algorithms\", \"Result\": \"Right\", \"Question\": \"O(n log n)\"}]";
    static final String JSON_BY_SUBJECT = "{\"System Design\": [{\"result\": \"partial\", \"question\": \"load balancer\", \"date\": \"2026-11-05\"}]}";
    static final String JSONL = "{\"subject\":\"PostgreSQL\",\"result\":\"fail\",\"date\":\"2026-12-01\"}\n{\"subject\":\"PostgreSQL\",\"result\":\"pass\"}\n";

    @TempDir
    Path root;

    @BeforeEach
    void setUp() throws IOException {
        Files.createDirectories(root.resolve("deep/er"));
        Files.createDirectories(root.resolve(".hidden"));
        write("bank.md", MD);
        write("deep/a.csv", CSV);
        write("deep/er/b.tsv", TSV);
        write("c.json", JSON_LIST);
        write("d.json", JSON_BY_SUBJECT);
        write("e.jsonl", JSONL);
        write("broken.json", "{not json");
        write("notes.txt", "ignored");
        write(".hidden/x.csv", CSV);
    }

    private void write(String name, String text) throws IOException {
        Files.writeString(root.resolve(name), text, StandardCharsets.UTF_8);
    }

    private ProgressRecord byId(List<ProgressRecord> records, String id) {
        return records.stream().filter(r -> r.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void allFormatsLoadAndBrokenFileIsReported() {
        DirectoryLoader.Result result = DirectoryLoader.load(root, null);
        assertEquals(5 + 2 + 1 + 1 + 1 + 2, result.records().size());
        assertEquals(1, result.errors().size());
        assertTrue(result.errors().get(0).contains("broken.json"));
    }

    @Test
    void hiddenFolderIsSkipped() {
        assertTrue(DirectoryLoader.load(root, null).records().stream().noneMatch(r -> r.source().endsWith("x.csv")));
    }

    @Test
    void subjects() {
        Set<String> subjects = DirectoryLoader.load(root, null).records().stream()
                .map(ProgressRecord::subject).collect(Collectors.toSet());
        for (String name : List.of("Django", "Python", "SQL", "Docker", "AWS", "FastAPI", "Algorithms", "System Design", "PostgreSQL")) {
            assertTrue(subjects.contains(name), name);
        }
    }

    @Test
    void markdownEscapedPipeAndColumns() {
        ProgressRecord d2 = byId(DirectoryLoader.load(root, null).records(), "D2");
        assertEquals("what is `a | b`", d2.question());
        assertEquals("the pipe", d2.missing());
        assertEquals("wrong", d2.result());
    }

    @Test
    void resultCategories() {
        String[][] cases = {{"acerto", "right"}, {"acerto com ressalva", "right_with_note"}, {"Right", "right"},
                {"parcial", "partial"}, {"erro", "wrong"}, {"fail", "wrong"}, {"esqueceu", "forgot"},
                {"something odd", "unknown"}, {"", "unknown"}, {"n\u00e3o soube", "wrong"}};
        for (String[] c : cases) {
            assertEquals(c[1], Contract.normalizeResult(c[0]), c[0]);
        }
    }

    @Test
    void badDateIsDroppedNotGuessed() {
        assertEquals("", byId(DirectoryLoader.load(root, null).records(), "E3").date());
    }

    @Test
    void summaryCountsAndUnmapped() {
        DirectoryLoader.Result result = DirectoryLoader.load(root, null);
        Summary summary = new Summary(result.records(), result.errors());
        assertEquals(result.records().size(), summary.totalRecords);
        assertEquals(result.records().size(), summary.overall.total());
        assertEquals(Map.of("something odd", 1), summary.unmappedResults);
        int dated = summary.byMonth.values().stream().mapToInt(Summary.Counts::total).sum();
        assertEquals(result.records().size(), dated + summary.undatedRecords);
        assertEquals(1, summary.bySubject.get("AWS").get("right"));
        assertEquals(1, summary.bySubject.get("AWS").get("partial"));
    }

    @Test
    void subjectMapMergesNamesCaseInsensitively() {
        Set<String> subjects = DirectoryLoader.load(root, Map.of("aws", "Cloud", "fastapi", "Web")).records().stream()
                .map(ProgressRecord::subject).collect(Collectors.toSet());
        assertTrue(subjects.contains("Cloud"));
        assertTrue(subjects.contains("Web"));
        assertFalse(subjects.contains("AWS"));
    }

    @Test
    void xlsxFromARealExcelFile() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/sample.xlsx")) {
            Files.copy(in, root.resolve("book.xlsx"), StandardCopyOption.REPLACE_EXISTING);
        }
        DirectoryLoader.Result result = DirectoryLoader.load(root, null);
        assertEquals(1, result.errors().size());
        List<ProgressRecord> mine = result.records().stream().filter(r -> r.source().endsWith("book.xlsx")).toList();
        assertEquals(4, mine.size()); // the "Notes" sheet has no result column
        Map<String, ProgressRecord> byQuestion = mine.stream().collect(Collectors.toMap(ProgressRecord::question, r -> r));
        assertEquals("2026-11-10", byQuestion.get("what is a pod").date());
        assertEquals("2026-11-15", byQuestion.get("what is state").date());
        assertEquals("", byQuestion.get("what is a module").date());
        assertEquals("forgot", byQuestion.get("what is a module").result());
        assertEquals(Set.of("Kubernetes", "Terraform"), mine.stream().map(ProgressRecord::subject).collect(Collectors.toSet()));
    }

    @Test
    void unknownExtensionsAreSniffed() throws IOException {
        write("as_csv.txt", CSV.replace("AWS", "Cloud9"));
        write("as_json.dat", JSON_LIST.replace("Algorithms", "Maths"));
        write("no_extension", JSONL.replace("PostgreSQL", "Redis"));
        Files.write(root.resolve("binary.dat"), new byte[]{(byte) 0xff, (byte) 0xfe, (byte) 0x80, (byte) 0x81, 0, 1, 2});
        write("random.txt", "just some words\nnothing to read here\n");
        DirectoryLoader.Result result = DirectoryLoader.load(root, null);
        Set<String> subjects = result.records().stream().map(ProgressRecord::subject).collect(Collectors.toSet());
        assertTrue(subjects.containsAll(Set.of("Cloud9", "Maths", "Redis")));
        assertEquals(1, result.errors().size()); // only broken.json
    }

    @Test
    void missingDirectory() {
        DirectoryLoader.Result result = DirectoryLoader.load(root.resolve("nope"), null);
        assertTrue(result.records().isEmpty());
        assertEquals(1, result.errors().size());
    }

    @Test
    void csvQuotesAndBom() throws IOException {
        write("quoted.csv", "\uFEFFResult,Question,Subject\nright,\"a, b \"\"quoted\"\"\",Maths\n");
        List<ProgressRecord> records = Readers.csv(root.resolve("quoted.csv"));
        assertEquals(1, records.size());
        assertEquals("a, b \"quoted\"", records.get(0).question());
    }

    @Test
    void docListsEveryFieldAndAlias() throws IOException {
        String doc = Files.readString(Path.of("..", "DATA-FORMAT.md"));
        for (Contract.Field field : Contract.FIELDS.values()) {
            assertTrue(doc.contains("`" + field.name() + "`"), field.name());
            for (String alias : field.aliases()) {
                assertTrue(doc.contains("`" + alias + "`"), alias);
            }
        }
    }
}
