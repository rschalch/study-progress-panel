package study.progresspanel.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A level file maps a question ID to its difficulty, so old answers can be placed without rewriting them. */
class LevelFileTest {
    @TempDir
    Path root;

    private static final String BANK = """
            ## Diagnostico \u00b7 Django

            | ID | Pergunta | Resultado |
            |---|---|---|
            | D1 | what is a view | acerto |
            | D2 | what is middleware | parcial |
            | D3 | what is an ORM | erro |
            """;

    private void write(String name, String text) throws IOException {
        Files.writeString(root.resolve(name), text, StandardCharsets.UTF_8);
    }

    private static ProgressRecord byId(List<ProgressRecord> records, String id) {
        return records.stream().filter(r -> r.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void markdownLevelFileGivesTheLevelByIdAndAddsNoAnswers() throws IOException {
        write("bank.md", BANK);
        write("levels.md", """
                | ID | N\u00edvel | Motivo |
                |---|---|---|
                | D1 | junior | basic idea |
                | D2 | pleno | needs the request cycle |
                | D3 | S\u00eanior | internals |
                """);
        List<ProgressRecord> records = DirectoryLoader.load(root, null).records();
        assertEquals(3, records.size(), "the level file must not count as answers");
        assertEquals("junior", byId(records, "D1").level());
        assertEquals("mid-senior", byId(records, "D2").level());
        assertEquals("senior", byId(records, "D3").level());
    }

    @Test
    void csvLevelFileWorksToo() throws IOException {
        write("bank.md", BANK);
        write("levels.csv", "id,level\nD1,specialist\nD2,junior\n");
        List<ProgressRecord> records = DirectoryLoader.load(root, null).records();
        assertEquals(3, records.size());
        assertEquals("specialist", byId(records, "D1").level());
        assertEquals("junior", byId(records, "D2").level());
        assertEquals("", byId(records, "D3").level(), "an id missing from the file stays without a level");
    }

    @Test
    void theAnswersOwnLevelColumnWins() throws IOException {
        write("bank.md", """
                | ID | Pergunta | Resultado | N\u00edvel |
                |---|---|---|---|
                | X1 | q | acerto | senior |
                | X2 | q | acerto | |
                """);
        write("levels.md", """
                | ID | N\u00edvel |
                |---|---|
                | X1 | junior |
                | X2 | junior |
                """);
        List<ProgressRecord> records = DirectoryLoader.load(root, null).records();
        assertEquals("senior", byId(records, "X1").level());
        assertEquals("junior", byId(records, "X2").level());
    }

    @Test
    void unknownLevelWordsAndUnknownIdsAreIgnored() throws IOException {
        write("bank.md", BANK);
        write("levels.md", """
                | ID | Nivel |
                |---|---|
                | D1 | very hard |
                | ZZ9 | senior |
                """);
        DirectoryLoader.Result result = DirectoryLoader.load(root, null);
        assertEquals("", byId(result.records(), "D1").level(), "a level word that is not recognised is not guessed");
        assertEquals(3, result.records().size());
        assertTrue(result.errors().isEmpty());
    }

    @Test
    void aTableWithAResultColumnIsNeverTreatedAsALevelFile() throws IOException {
        write("bank.md", """
                | ID | Pergunta | Resultado | Nivel |
                |---|---|---|---|
                | A1 | q | acerto | junior |
                """);
        List<ProgressRecord> records = DirectoryLoader.load(root, null).records();
        assertEquals(1, records.size());
        assertEquals("junior", records.get(0).level());
    }
}
