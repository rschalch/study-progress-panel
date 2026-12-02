package study.progresspanel.data;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The path to Specialist: for every subject of a catalog, how many of the fixed questions of each level are answered.
 * A question counts when the latest attempt at it is right or right with note. A level is complete when all its
 * questions count and every level below it is complete; the overall level is the lowest level that every subject
 * has completed. It is a count of answers, not a grade.
 */
public final class PathModel {
    private PathModel() {}

    /** total: questions in the cell; done: those that count; open: asked, but the latest attempt does not count. */
    public record Cell(String tier, int total, int done, int open) {
        public boolean complete() {
            return total > 0 && done == total;
        }
    }

    /** level: highest completed level or null. working: the first level not completed, or null when all are. */
    public record SubjectRow(String subject, List<Cell> cells, String level, String working) {}

    public record OpenQuestion(String subject, String tier, String id, String question, String result) {}

    /** overallLevel: the lowest level every subject completed, or null. */
    public record Report(List<SubjectRow> rows, String overallLevel, List<OpenQuestion> open, int slots, int done) {}

    public static boolean counts(String result) {
        return "right".equals(result) || "right_with_note".equals(result);
    }

    public static Report compute(List<Catalog.Slot> catalog, List<ProgressRecord> records) {
        Map<String, ProgressRecord> byId = new HashMap<>();
        for (ProgressRecord record : records) {
            if (!record.id().isEmpty()) {
                byId.put(record.id(), record); // the last one in the data wins
            }
        }
        Map<String, Map<String, List<Catalog.Slot>>> grouped = new LinkedHashMap<>();
        Map<String, Catalog.Slot> seen = new HashMap<>();
        for (Catalog.Slot slot : catalog) {
            String key = slot.subject() + "\u0000" + slot.id();
            Catalog.Slot previous = seen.put(key, slot);
            Map<String, List<Catalog.Slot>> tiers = grouped.computeIfAbsent(slot.subject(), k -> new LinkedHashMap<>());
            if (previous != null) {
                tiers.get(previous.tier()).remove(previous); // the same question listed twice counts once
            }
            tiers.computeIfAbsent(slot.tier(), k -> new ArrayList<>()).add(slot);
        }
        List<SubjectRow> rows = new ArrayList<>();
        List<OpenQuestion> open = new ArrayList<>();
        int slots = 0;
        int done = 0;
        int overall = LevelModel.TIERS.size() - 1;
        for (Map.Entry<String, Map<String, List<Catalog.Slot>>> subject : grouped.entrySet()) {
            List<Cell> cells = new ArrayList<>();
            String working = null;
            boolean lowerComplete = true;
            int reached = -1;
            for (int i = 0; i < LevelModel.TIERS.size(); i++) {
                String tier = LevelModel.TIERS.get(i);
                List<Catalog.Slot> list = subject.getValue().getOrDefault(tier, List.of());
                int cellDone = 0;
                int cellOpen = 0;
                List<OpenQuestion> cellQuestions = new ArrayList<>();
                for (Catalog.Slot slot : list) {
                    ProgressRecord latest = latest(slot, byId);
                    if (latest == null) {
                        continue;
                    }
                    if (counts(latest.result())) {
                        cellDone++;
                    } else if (!"unknown".equals(latest.result())) {
                        cellOpen++;
                        cellQuestions.add(new OpenQuestion(subject.getKey(), tier, slot.id(),
                                slot.question().isEmpty() ? latest.question() : slot.question(), latest.result()));
                    }
                }
                Cell cell = new Cell(tier, list.size(), cellDone, cellOpen);
                cells.add(cell);
                slots += list.size();
                done += cellDone;
                if (lowerComplete && cell.complete()) {
                    reached = i;
                } else if (lowerComplete) {
                    lowerComplete = false;
                    working = tier;
                    open.addAll(cellQuestions);
                }
            }
            String level = reached >= 0 ? LevelModel.TIERS.get(reached) : null;
            overall = Math.min(overall, reached);
            rows.add(new SubjectRow(subject.getKey(), cells, level, working));
        }
        String overallLevel = rows.isEmpty() || overall < 0 ? null : LevelModel.TIERS.get(overall);
        return new Report(rows, overallLevel, open, slots, done);
    }

    /** The latest attempt: the last of the question's own ID and its redos that has a record. */
    private static ProgressRecord latest(Catalog.Slot slot, Map<String, ProgressRecord> byId) {
        ProgressRecord found = byId.get(slot.id());
        for (String retry : slot.retries()) {
            ProgressRecord again = byId.get(retry);
            if (again != null) {
                found = again;
            }
        }
        return found;
    }
}
