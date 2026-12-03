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

    /** Subject shown for answers whose question is not in the plan (step-back questions, other practice). */
    public static final String OUTSIDE = "Outside the plan";

    /**
     * Gives every answer the subject of the plan question it belongs to (the question itself or one of its redos), so a
     * table by subject lists the subjects of the plan instead of the many section names of the data files. Answers
     * that match no plan question go under OUTSIDE; nothing is guessed from their text.
     */
    public static List<ProgressRecord> withPlanSubjects(List<Catalog.Slot> catalog, List<ProgressRecord> records) {
        Map<String, String> subjectOf = new HashMap<>();
        for (Catalog.Slot slot : catalog) {
            subjectOf.put(slot.id(), slot.subject());
            for (String retry : slot.retries()) {
                subjectOf.putIfAbsent(retry, slot.subject());
            }
        }
        List<ProgressRecord> out = new ArrayList<>();
        for (ProgressRecord record : records) {
            out.add(record.withSubject(subjectOf.getOrDefault(record.id(), OUTSIDE)));
        }
        return out;
    }

    /** One subject over time: done[i] = questions done as of periods[i]; total = questions of the subject in the plan. */
    public record TimelineRow(String subject, String lastAnswer, List<Integer> done, int total) {}

    /** periods: the first is UNDATED, then one per month that has dated answers, oldest first. */
    public record Timeline(List<String> periods, List<TimelineRow> rows) {}

    public static final String UNDATED = "";

    /**
     * Questions done per subject as of the end of each month. Answers without a date cannot be placed in time, so they
     * form the first column on their own and are counted in every later column as if they came first (an assumption,
     * stated in the panel). lastAnswer is the newest date among the subject's dated answers, or "".
     */
    public static Timeline timeline(List<Catalog.Slot> catalog, List<ProgressRecord> records) {
        Map<String, Map<String, Catalog.Slot>> subjects = new LinkedHashMap<>();
        for (Catalog.Slot slot : catalog) {
            subjects.computeIfAbsent(slot.subject(), k -> new LinkedHashMap<>()).put(slot.id(), slot);
        }
        Map<String, String> subjectOf = new HashMap<>();
        for (Catalog.Slot slot : catalog) {
            subjectOf.put(slot.id(), slot.subject());
            for (String retry : slot.retries()) {
                subjectOf.putIfAbsent(retry, slot.subject());
            }
        }
        java.util.TreeSet<String> months = new java.util.TreeSet<>();
        Map<String, String> last = new HashMap<>();
        for (ProgressRecord record : records) {
            String subject = subjectOf.get(record.id());
            String date = record.date();
            if (subject == null || date.length() < 10) {
                continue;
            }
            months.add(date.substring(0, 7));
            last.merge(subject, date, (a, b) -> a.compareTo(b) >= 0 ? a : b);
        }
        List<String> periods = new ArrayList<>();
        periods.add(UNDATED);
        periods.addAll(months);
        Map<String, Map<String, ProgressRecord>> byPeriod = new LinkedHashMap<>();
        for (String period : periods) {
            Map<String, ProgressRecord> byId = new HashMap<>();
            for (ProgressRecord record : records) {
                String date = record.date();
                boolean undated = date.length() < 10;
                boolean eligible = period.equals(UNDATED) ? undated : undated || date.substring(0, 7).compareTo(period) <= 0;
                if (eligible && !record.id().isEmpty()) {
                    byId.put(record.id(), record);
                }
            }
            byPeriod.put(period, byId);
        }
        List<TimelineRow> rows = new ArrayList<>();
        for (Map.Entry<String, Map<String, Catalog.Slot>> subject : subjects.entrySet()) {
            List<Integer> done = new ArrayList<>();
            for (String period : periods) {
                int count = 0;
                for (Catalog.Slot slot : subject.getValue().values()) {
                    ProgressRecord latest = latest(slot, byPeriod.get(period));
                    if (latest != null && counts(latest.result())) {
                        count++;
                    }
                }
                done.add(count);
            }
            rows.add(new TimelineRow(subject.getKey(), last.getOrDefault(subject.getKey(), ""), done, subject.getValue().size()));
        }
        return new Timeline(periods, rows);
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
