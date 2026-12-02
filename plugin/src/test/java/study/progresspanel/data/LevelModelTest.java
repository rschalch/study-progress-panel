package study.progresspanel.data;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LevelModelTest {
    static final LevelModel.Config CFG = LevelModel.Config.defaults();

    static ProgressRecord rec(String subject, String level, String result, String question, String missing) {
        return new ProgressRecord(subject, "", "", "", question, result, result, "", missing, "src", level);
    }

    static void add(List<ProgressRecord> list, String subject, String level, String result, int times) {
        for (int i = 0; i < times; i++) {
            list.add(rec(subject, level, result, "q-" + level + "-" + result + "-" + i, ""));
        }
    }

    @Test
    void noLevelTagsMeansNoLevel() {
        List<ProgressRecord> records = new ArrayList<>();
        add(records, "SQL", "", "right", 20);
        LevelModel.Placement p = LevelModel.place(records, CFG, 8);
        assertEquals(LevelModel.Status.NO_LEVEL_DATA, p.status());
        assertNull(p.level());
        assertNull(p.nextTier());
        assertEquals(20, p.untiered());
        assertEquals("no level data", LevelReport.label(p));
    }

    @Test
    void notEnoughDataForJunior() {
        List<ProgressRecord> records = new ArrayList<>();
        add(records, "SQL", "junior", "right", 3);
        LevelModel.Placement p = LevelModel.place(records, CFG, 8);
        assertEquals(LevelModel.Status.NOT_ENOUGH_DATA, p.status());
        assertEquals("junior", p.nextTier());
        assertEquals(2, p.moreAnswersNeeded());
        assertEquals("not enough data", LevelReport.label(p));
    }

    @Test
    void belowJuniorWhenScoreIsLow() {
        List<ProgressRecord> records = new ArrayList<>();
        add(records, "SQL", "junior", "right", 2);
        add(records, "SQL", "junior", "wrong", 3);
        LevelModel.Placement p = LevelModel.place(records, CFG, 8);
        assertEquals(LevelModel.Status.BELOW_JUNIOR, p.status());
        assertEquals(5, p.moreAnswersNeeded()); // (2+5)/(5+5) = 70%
        assertEquals("below Junior", LevelReport.label(p));
    }

    @Test
    void placedAtJuniorWithGapToMidSenior() {
        List<ProgressRecord> records = new ArrayList<>();
        add(records, "SQL", "junior", "right", 5);
        add(records, "SQL", "mid-senior", "right", 2);
        add(records, "SQL", "mid-senior", "wrong", 3);
        LevelModel.Placement p = LevelModel.place(records, CFG, 8);
        assertEquals(LevelModel.Status.PLACED, p.status());
        assertEquals("junior", p.level());
        assertEquals("mid-senior", p.nextTier());
        assertEquals(5, p.moreAnswersNeeded());
        assertEquals(3, p.weakPoints().size());
        assertEquals("mid-senior", p.weakPoints().get(0).tier());
        assertEquals("Level: Junior", LevelReport.headline(p, CFG));
    }

    @Test
    void aSkippedLevelDoesNotCount() {
        List<ProgressRecord> records = new ArrayList<>();
        add(records, "SQL", "junior", "right", 5);
        add(records, "SQL", "mid-senior", "wrong", 5);
        add(records, "SQL", "senior", "right", 10);
        LevelModel.Placement p = LevelModel.place(records, CFG, 8);
        assertEquals("junior", p.level());
        assertEquals("mid-senior", p.nextTier());
    }

    @Test
    void topLevel() {
        List<ProgressRecord> records = new ArrayList<>();
        for (String tier : LevelModel.TIERS) {
            add(records, "SQL", tier, "right", 5);
        }
        LevelModel.Placement p = LevelModel.place(records, CFG, 8);
        assertEquals(LevelModel.Status.TOP, p.status());
        assertEquals("specialist", p.level());
        assertNull(p.nextTier());
        assertTrue(LevelReport.nextSteps(p, CFG).isEmpty());
        assertEquals("Level: Specialist (the top level)", LevelReport.headline(p, CFG));
    }

    @Test
    void unrecognisedResultsAreLeftOut() {
        List<ProgressRecord> records = new ArrayList<>();
        add(records, "SQL", "junior", "right", 5);
        add(records, "SQL", "junior", "unknown", 10);
        LevelModel.Placement p = LevelModel.place(records, CFG, 8);
        assertEquals(5, p.tiers().get(0).answers());
        assertEquals(10, p.untiered());
        assertEquals("junior", p.level());
    }

    @Test
    void partialAndNotedAnswersUseThePointsTable() {
        List<ProgressRecord> records = new ArrayList<>();
        add(records, "SQL", "junior", "right_with_note", 4); // 0.75 each
        add(records, "SQL", "junior", "partial", 1);          // 0.5
        LevelModel.Placement p = LevelModel.place(records, CFG, 8);
        assertEquals(0.70, p.tiers().get(0).score(), 1e-9);
        assertEquals("junior", p.level()); // exactly at the pass score counts
    }

    @Test
    void moreAnswersNeededIsExactAndMinimal() {
        String[] results = {"right", "right_with_note", "partial", "forgot", "wrong"};
        for (int answers = 0; answers <= 9; answers++) {
            for (int shift = 0; shift < results.length; shift++) {
                List<ProgressRecord> records = new ArrayList<>();
                add(records, "S", "junior", "right", 5);
                for (int i = 0; i < answers; i++) {
                    records.add(rec("S", "mid-senior", results[(i + shift) % results.length], "q" + i, ""));
                }
                LevelModel.Placement p = LevelModel.place(records, CFG, 8);
                if (p.nextTier() == null || !p.nextTier().equals("mid-senior")) {
                    continue; // already reached
                }
                int more = p.moreAnswersNeeded();
                assertTrue(reaches(records, more), "answers=" + answers + " shift=" + shift + " more=" + more);
                if (more > 0) {
                    assertTrue(!reaches(records, more - 1), "not minimal: answers=" + answers + " shift=" + shift + " more=" + more);
                }
            }
        }
    }

    private static boolean reaches(List<ProgressRecord> records, int moreRight) {
        List<ProgressRecord> copy = new ArrayList<>(records);
        add(copy, "S", "mid-senior", "right", moreRight);
        return LevelModel.place(copy, CFG, 8).tiers().get(1).passed();
    }

    @Test
    void weakPointsAreOrderedAndLimited() {
        List<ProgressRecord> records = new ArrayList<>();
        add(records, "SQL", "junior", "right", 4);
        records.add(rec("SQL", "junior", "partial", "joins", "outer join"));
        records.add(rec("SQL", "mid-senior", "forgot", "index", ""));
        records.add(rec("SQL", "mid-senior", "wrong", "explain", "reading the plan"));
        LevelModel.Placement p = LevelModel.place(records, CFG, 2);
        assertEquals(2, p.weakPoints().size());
        assertEquals("explain", p.weakPoints().get(0).question()); // next tier first, worst result first
        assertEquals("index", p.weakPoints().get(1).question());
        assertEquals("[mid-senior] explain - wrong (missing: reading the plan)",
                LevelReport.weakPoint(p.weakPoints().get(0), false));
    }

    @Test
    void placementPerSubject() {
        List<ProgressRecord> records = new ArrayList<>();
        add(records, "SQL", "junior", "right", 5);
        add(records, "AWS", "junior", "wrong", 5);
        Map<String, LevelModel.Placement> bySubject = LevelModel.placeBySubject(records, CFG, 3);
        assertEquals("junior", bySubject.get("SQL").level());
        assertEquals(LevelModel.Status.BELOW_JUNIOR, bySubject.get("AWS").status());
        assertEquals("junior", LevelModel.place(records, CFG, 3).tiers().get(0).tier());
    }

    @Test
    void configParsing() {
        LevelModel.Config c = LevelModel.Config.parse("{\"pass_score\": 0.8, \"min_answers_per_tier\": 3, \"points\": {\"partial\": 0.4}}");
        assertEquals(0.8, c.passScore(), 1e-9);
        assertEquals(3, c.minAnswersPerTier());
        assertEquals(0.4, c.points().get("partial"), 1e-9);
        assertEquals(1.0, c.points().get("right"), 1e-9);
        assertEquals(LevelModel.Config.defaults().passScore(), LevelModel.Config.parse("{}").passScore(), 1e-9);
        for (String bad : new String[]{"[]", "{\"pass_score\": 1}", "{\"pass_score\": 0}", "{\"min_answers_per_tier\": 0}",
                "{\"points\": {\"great\": 1}}", "{\"points\": {\"right\": 2}}", "{\"pass_score\": \"high\"}", "{nope"}) {
            assertThrows(IllegalArgumentException.class, () -> LevelModel.Config.parse(bad), bad);
        }
        assertTrue(c.describe().contains("80%"));
    }

    @Test
    void levelWords() {
        String[][] cases = {{"junior", "junior"}, {"J\u00fanior", "junior"}, {"Jr", "junior"}, {"mid-senior", "mid-senior"},
                {"Mid", "mid-senior"}, {"pleno", "mid-senior"}, {"senior", "senior"}, {"S\u00eanior", "senior"},
                {"Specialist", "specialist"}, {"especialista", "specialist"}, {"expert", "specialist"},
                {"", ""}, {"hard", ""}, {"3", ""}};
        for (String[] c : cases) {
            assertEquals(c[1], Contract.normalizeLevel(c[0]), c[0]);
        }
    }

    @Test
    void levelColumnIsReadFromFiles() throws Exception {
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("levels");
        java.nio.file.Files.writeString(dir.resolve("a.csv"),
                "subject,question,result,level\nSQL,joins,right,Junior\nSQL,index,wrong,s\u00eanior\nSQL,plain,right,\n");
        List<ProgressRecord> records = DirectoryLoader.load(dir, null).records();
        assertEquals(3, records.size());
        assertEquals("junior", records.get(0).level());
        assertEquals("senior", records.get(1).level());
        assertEquals("", records.get(2).level());
    }
}
