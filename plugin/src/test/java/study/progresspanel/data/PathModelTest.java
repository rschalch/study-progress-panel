package study.progresspanel.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The path to Specialist counts fixed questions, by subject and level, from the latest attempt. */
class PathModelTest {
    @TempDir
    Path root;

    private static Catalog.Slot slot(String subject, String tier, String id, String... retries) {
        return new Catalog.Slot(subject, tier, id, id, "question " + id, List.of(retries));
    }

    private static ProgressRecord answer(String id, String result) {
        return new ProgressRecord("", "", id, "", "", result, result, "", "", "", "");
    }

    private static PathModel.Cell cell(PathModel.Report report, String subject, String tier) {
        return report.rows().stream().filter(r -> r.subject().equals(subject)).findFirst().orElseThrow()
                .cells().stream().filter(c -> c.tier().equals(tier)).findFirst().orElseThrow();
    }

    @Test
    void onlyRightAndRightWithNoteCount() {
        List<Catalog.Slot> catalog = List.of(slot("Django", "junior", "D1"), slot("Django", "junior", "D2"),
                slot("Django", "junior", "D3"), slot("Django", "junior", "D4"), slot("Django", "junior", "D5"));
        List<ProgressRecord> records = List.of(answer("D1", "right"), answer("D2", "right_with_note"),
                answer("D3", "partial"), answer("D4", "wrong"));
        PathModel.Cell junior = cell(PathModel.compute(catalog, records), "Django", "junior");
        assertEquals(5, junior.total());
        assertEquals(2, junior.done());
        assertEquals(2, junior.open(), "partial and wrong were asked but do not count; D5 was never asked");
    }

    @Test
    void theLatestAttemptDecides() {
        List<Catalog.Slot> catalog = List.of(slot("SQL", "junior", "Q4", "Q5", "Q8"), slot("SQL", "junior", "Q9", "Q10"));
        List<ProgressRecord> records = List.of(answer("Q4", "wrong"), answer("Q5", "partial"), answer("Q8", "right"),
                answer("Q9", "right"), answer("Q10", "wrong"));
        PathModel.Cell junior = cell(PathModel.compute(catalog, records), "SQL", "junior");
        assertEquals(1, junior.done(), "Q4 was fixed in the last try; Q9 got worse in the redo");
        assertEquals(1, junior.open());
    }

    @Test
    void questionsOutsideTheCatalogAreNotCounted() {
        List<Catalog.Slot> catalog = List.of(slot("SQL", "junior", "Q1"));
        List<ProgressRecord> records = List.of(answer("Q1", "right"), answer("Q6", "right"), answer("Q7", "right"));
        PathModel.Report report = PathModel.compute(catalog, records);
        assertEquals(1, report.slots());
        assertEquals(1, report.done(), "step-back questions are not in the plan, so they add nothing");
    }

    @Test
    void aLevelNeedsEveryQuestionAndEveryLevelBelow() {
        List<Catalog.Slot> catalog = new ArrayList<>(List.of(
                slot("A", "junior", "A1"), slot("A", "junior", "A2"), slot("A", "mid-senior", "A3"), slot("A", "mid-senior", "A4"),
                slot("B", "junior", "B1"), slot("B", "junior", "B2"), slot("B", "mid-senior", "B3"), slot("B", "mid-senior", "B4")));
        List<ProgressRecord> records = new ArrayList<>(List.of(answer("A1", "right"), answer("A2", "right"),
                answer("A3", "right"), answer("A4", "right"), answer("B1", "right"), answer("B2", "right"), answer("B3", "right")));
        PathModel.Report report = PathModel.compute(catalog, records);
        assertEquals("mid-senior", report.rows().get(0).level());
        assertEquals("senior", report.rows().get(0).working(), "a level with no questions in the catalog is not complete");
        assertEquals("junior", report.rows().get(1).level());
        assertEquals("mid-senior", report.rows().get(1).working());
        assertEquals("junior", report.overallLevel(), "the overall level is the lowest level every subject completed");
        records.add(answer("B4", "right_with_note"));
        assertEquals("mid-senior", PathModel.compute(catalog, records).overallLevel());
    }

    @Test
    void aHigherLevelDoesNotCountWhileALowerOneIsOpen() {
        List<Catalog.Slot> catalog = List.of(slot("A", "junior", "A1"), slot("A", "junior", "A2"), slot("A", "mid-senior", "A3"));
        List<ProgressRecord> records = List.of(answer("A1", "right"), answer("A3", "right"));
        PathModel.Report report = PathModel.compute(catalog, records);
        assertNull(report.overallLevel());
        assertNull(report.rows().get(0).level());
        assertEquals("junior", report.rows().get(0).working());
    }

    @Test
    void openQuestionsAreListedForTheLevelBeingWorkedOn() {
        List<Catalog.Slot> catalog = List.of(slot("A", "junior", "A1"), slot("A", "junior", "A2"), slot("A", "mid-senior", "A3"));
        List<ProgressRecord> records = List.of(answer("A1", "right"), answer("A2", "wrong"), answer("A3", "wrong"));
        PathModel.Report report = PathModel.compute(catalog, records);
        assertEquals(1, report.open().size(), "A3 is a level above the one being worked on");
        assertEquals("A2", report.open().get(0).id());
        assertEquals("wrong", report.open().get(0).result());
    }

    @Test
    void anEmptyCatalogHasNoLevel() {
        PathModel.Report report = PathModel.compute(List.of(), List.of(answer("A1", "right")));
        assertNull(report.overallLevel());
        assertTrue(report.rows().isEmpty());
    }

    @Test
    void theCatalogFileIsReadAndAddsNoAnswers() throws IOException {
        Files.writeString(root.resolve("bank.md"), """
                ## Diagnostico \u00b7 Django

                | ID | Pergunta | Resultado |
                |---|---|---|
                | D1 | what is a view | acerto |
                | D2 | what is middleware | erro |
                """, StandardCharsets.UTF_8);
        Files.writeString(root.resolve("path.md"), """
                | Matéria | Junior | Mid-Senior |
                |---|---|---|
                | Django | 2 | 2 |

                ### Django · Junior

                | Nº | ID | Nível | Matéria | Tipo | Tema | Pergunta | Refeitas |
                |---|---|---|---|---|---|---|---|
                | DJ-J01 | D1 | junior | Django | conceito | view | what is a view | |
                | DJ-J02 | D2 | junior | Django | conceito | middleware | what is middleware | D3, D4 |
                | DJ-J03 | DJ-J03 | junior | Django | exercício | orm | write a query | |
                """, StandardCharsets.UTF_8);
        DirectoryLoader.Result result = DirectoryLoader.load(root, null);
        assertEquals(2, result.records().size(), "catalog rows are plans, not answers");
        assertEquals(3, result.catalog().size());
        assertEquals(List.of("D3", "D4"), result.catalog().get(1).retries());
        assertEquals("Django", result.catalog().get(2).subject());
        assertEquals("junior", result.records().get(0).level(), "the catalog is also a level file for old answers");
        assertTrue(result.errors().isEmpty());
    }

    private static ProgressRecord dated(String id, String result, String date) {
        return new ProgressRecord("", "", id, date, "", result, result, "", "", "", "");
    }

    @Test
    void theTimelineCountsQuestionsDoneAsOfEachMonth() {
        List<Catalog.Slot> catalog = List.of(slot("S", "junior", "A1"), slot("S", "junior", "A2", "A2b"), slot("S", "junior", "A3"));
        List<ProgressRecord> records = List.of(dated("A1", "right", ""), dated("A2", "wrong", "2026-11-02"),
                dated("A2b", "right", "2026-12-03"), dated("A3", "right_with_note", "2026-12-05"));
        PathModel.Timeline timeline = PathModel.timeline(catalog, records);
        assertEquals(List.of("", "2026-11", "2026-12"), timeline.periods());
        PathModel.TimelineRow row = timeline.rows().get(0);
        assertEquals(List.of(1, 1, 3), row.done(), "undated A1 counts everywhere; A2 only after its redo; A3 in December");
        assertEquals(3, row.total());
        assertEquals("2026-12-05", row.lastAnswer());
    }

    @Test
    void withoutAnyDateOnlyTheUndatedColumnExistsAndOtherAnswersAreIgnored() {
        List<Catalog.Slot> catalog = List.of(slot("S", "junior", "A1"), slot("S", "junior", "A2"));
        List<ProgressRecord> records = List.of(dated("A1", "right", ""), dated("Z9", "right", "2026-11-02"));
        PathModel.Timeline timeline = PathModel.timeline(catalog, records);
        assertEquals(List.of(""), timeline.periods(), "a dated answer outside the plan adds no month");
        assertEquals(List.of(1), timeline.rows().get(0).done());
        assertEquals("", timeline.rows().get(0).lastAnswer());
    }

    @Test
    void answersTakeTheSubjectOfTheirPlanQuestionOrFallUnderOutside() {
        List<Catalog.Slot> catalog = List.of(slot("Django", "junior", "D1", "D1b"), slot("AWS", "junior", "W1"));
        List<ProgressRecord> records = List.of(answer("D1", "wrong"), answer("D1b", "right"), answer("W1", "right"), answer("Z9", "right"));
        List<ProgressRecord> shown = PathModel.withPlanSubjects(catalog, records);
        assertEquals("Django", shown.get(0).subject());
        assertEquals("Django", shown.get(1).subject(), "a redo belongs to the subject of its question");
        assertEquals("AWS", shown.get(2).subject());
        assertEquals(PathModel.OUTSIDE, shown.get(3).subject(), "nothing is guessed from a question that is not in the plan");
        assertEquals(4, shown.size());
    }
}
