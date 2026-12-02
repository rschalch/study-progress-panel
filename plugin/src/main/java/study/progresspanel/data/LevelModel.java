package study.progresspanel.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Places a person on a ladder (Junior, Mid-Senior, Senior, Specialist) from tagged answers.
 * It is an estimate from the data given, with explicit and editable rules; it never guesses a level
 * for answers that carry no level tag.
 */
public final class LevelModel {
    private LevelModel() {}

    public static final List<String> TIERS = List.of("junior", "mid-senior", "senior", "specialist");
    public static final Map<String, String> NAMES = Map.of(
            "junior", "Junior", "mid-senior", "Mid-Senior", "senior", "Senior", "specialist", "Specialist");

    /** pass_score: share of points needed (0 to 1, exclusive of 1). points: result category -> points for one answer. */
    public record Config(double passScore, int minAnswersPerTier, Map<String, Double> points) {
        public static Config defaults() {
            Map<String, Double> points = new LinkedHashMap<>();
            points.put("right", 1.0);
            points.put("right_with_note", 0.75);
            points.put("partial", 0.5);
            points.put("forgot", 0.25);
            points.put("wrong", 0.0);
            return new Config(0.70, 5, points);
        }

        public static Config parse(String json) {
            Object data = MiniJson.parse(json);
            if (!(data instanceof Map<?, ?> map)) {
                throw new IllegalArgumentException("the level rules file must be a JSON object");
            }
            Config base = defaults();
            double pass = number(map.get("pass_score"), base.passScore(), "pass_score");
            if (pass <= 0 || pass >= 1) {
                throw new IllegalArgumentException("pass_score must be above 0 and below 1 (for example 0.7)");
            }
            int min = (int) number(map.get("min_answers_per_tier"), base.minAnswersPerTier(), "min_answers_per_tier");
            if (min < 1) {
                throw new IllegalArgumentException("min_answers_per_tier must be at least 1");
            }
            Map<String, Double> points = new LinkedHashMap<>(base.points());
            if (map.get("points") instanceof Map<?, ?> custom) {
                for (Map.Entry<?, ?> entry : custom.entrySet()) {
                    String key = entry.getKey().toString();
                    if (!base.points().containsKey(key)) {
                        throw new IllegalArgumentException("unknown result in points: " + key);
                    }
                    double value = number(entry.getValue(), 0, "points." + key);
                    if (value < 0 || value > 1) {
                        throw new IllegalArgumentException("points." + key + " must be between 0 and 1");
                    }
                    points.put(key, value);
                }
            }
            return new Config(pass, min, points);
        }

        public static Config read(Path file) throws IOException {
            return parse(Files.readString(file));
        }

        private static double number(Object value, double fallback, String name) {
            if (value == null) {
                return fallback;
            }
            if (value instanceof Double d) {
                return d;
            }
            throw new IllegalArgumentException(name + " must be a number");
        }

        public String describe() {
            StringBuilder out = new StringBuilder();
            out.append(String.format(Locale.ROOT,
                    "A level counts as reached when at least %d answers carry its tag and the score is %.0f%% or more, "
                            + "and every level below it is reached too. Points per answer: ", minAnswersPerTier, passScore * 100));
            boolean first = true;
            for (Map.Entry<String, Double> entry : points.entrySet()) {
                out.append(first ? "" : ", ").append(entry.getKey()).append(' ').append(trim(entry.getValue()));
                first = false;
            }
            return out.append(". Results not recognised are left out.").toString();
        }

        private static String trim(double value) {
            return value == Math.rint(value) ? Long.toString((long) value) : String.format(Locale.ROOT, "%.2f", value);
        }
    }

    public enum Status { NO_LEVEL_DATA, NOT_ENOUGH_DATA, BELOW_JUNIOR, PLACED, TOP }

    public record TierResult(String tier, int answers, double score, boolean enoughData, boolean passed) {}

    public record WeakPoint(String tier, String subject, String id, String question, String result, String missing) {}

    /**
     * level: the highest tier reached, or null. nextTier: the tier to work on, or null at the top.
     * moreAnswersNeeded: how many more RIGHT answers at the next tier would be enough (best case).
     */
    public record Placement(Status status, String level, List<TierResult> tiers, String nextTier,
                            int moreAnswersNeeded, List<WeakPoint> weakPoints, int tiered, int untiered) {}

    private static final List<String> SEVERITY = List.of("wrong", "forgot", "partial");
    private static final double EPS = 1e-9;

    public static Placement place(List<ProgressRecord> records, Config config, int maxWeakPoints) {
        int tiered = 0;
        int untiered = 0;
        Map<String, List<ProgressRecord>> byTier = new LinkedHashMap<>();
        for (String tier : TIERS) {
            byTier.put(tier, new ArrayList<>());
        }
        for (ProgressRecord record : records) {
            if (record.level().isEmpty() || !config.points().containsKey(record.result())) {
                untiered++;
                continue;
            }
            tiered++;
            byTier.get(record.level()).add(record);
        }
        List<TierResult> tiers = new ArrayList<>();
        double[] sums = new double[TIERS.size()];
        for (int i = 0; i < TIERS.size(); i++) {
            List<ProgressRecord> items = byTier.get(TIERS.get(i));
            for (ProgressRecord record : items) {
                sums[i] += config.points().get(record.result());
            }
            int answers = items.size();
            double score = answers == 0 ? 0 : sums[i] / answers;
            boolean enough = answers >= config.minAnswersPerTier();
            tiers.add(new TierResult(TIERS.get(i), answers, score, enough, enough && score + EPS >= config.passScore()));
        }
        int reached = -1;
        for (int i = 0; i < tiers.size() && tiers.get(i).passed(); i++) {
            reached = i;
        }
        Status status;
        if (tiered == 0) {
            status = Status.NO_LEVEL_DATA;
        } else if (reached == TIERS.size() - 1) {
            status = Status.TOP;
        } else if (reached >= 0) {
            status = Status.PLACED;
        } else if (!tiers.get(0).enoughData()) {
            status = Status.NOT_ENOUGH_DATA;
        } else {
            status = Status.BELOW_JUNIOR;
        }
        String level = reached >= 0 ? TIERS.get(reached) : null;
        int nextIndex = reached + 1;
        String nextTier = status == Status.NO_LEVEL_DATA || nextIndex >= TIERS.size() ? null : TIERS.get(nextIndex);
        int more = 0;
        List<WeakPoint> weak = new ArrayList<>();
        if (nextTier != null) {
            TierResult next = tiers.get(nextIndex);
            double missingPoints = config.passScore() * next.answers() - sums[nextIndex];
            int forScore = missingPoints <= EPS ? 0 : (int) Math.ceil(missingPoints / (1 - config.passScore()) - EPS);
            int forCount = Math.max(0, config.minAnswersPerTier() - next.answers());
            more = Math.max(forScore, forCount);
            for (int i = nextIndex; i >= 0 && weak.size() < maxWeakPoints; i--) {
                List<ProgressRecord> bad = new ArrayList<>();
                for (ProgressRecord record : byTier.get(TIERS.get(i))) {
                    if (SEVERITY.contains(record.result())) {
                        bad.add(record);
                    }
                }
                bad.sort(Comparator.comparingInt(record -> SEVERITY.indexOf(record.result())));
                for (ProgressRecord record : bad) {
                    if (weak.size() >= maxWeakPoints) {
                        break;
                    }
                    weak.add(new WeakPoint(record.level(), record.subject(), record.id(), record.question(),
                            record.result(), record.missing()));
                }
            }
        }
        return new Placement(status, level, tiers, nextTier, more, weak, tiered, untiered);
    }

    /**
     * One rung of the plan. rightAnswersNeeded: how many more RIGHT answers at this level would be enough on their
     * own (best case: every new answer is fully right, so it is a minimum, not a forecast). totalFromNow: the running
     * total from the lowest level that is not reached up to this one, because a level counts only when every level
     * below it is reached too.
     */
    public record PlanStep(String tier, boolean reached, int answers, double score, int rightAnswersNeeded,
                           int totalFromNow) {}

    /** The plan from Junior to Specialist: for each level, what is still needed, with a running total. */
    public static List<PlanStep> plan(Placement placement, Config config) {
        List<PlanStep> steps = new ArrayList<>();
        boolean lowerReached = true;
        int total = 0;
        for (TierResult tier : placement.tiers()) {
            double points = tier.score() * tier.answers();
            double missingPoints = config.passScore() * tier.answers() - points;
            int forScore = missingPoints <= EPS ? 0 : (int) Math.ceil(missingPoints / (1 - config.passScore()) - EPS);
            int forCount = Math.max(0, config.minAnswersPerTier() - tier.answers());
            int needed = Math.max(forScore, forCount);
            boolean reached = lowerReached && tier.passed();
            if (!reached) {
                total += needed;
            }
            steps.add(new PlanStep(tier.tier(), reached, tier.answers(), tier.score(), needed, total));
            lowerReached = reached;
        }
        return steps;
    }

    public static Map<String, Placement> placeBySubject(List<ProgressRecord> records, Config config, int maxWeakPoints) {
        Map<String, List<ProgressRecord>> groups = new TreeMap<>();
        for (ProgressRecord record : records) {
            groups.computeIfAbsent(record.subject(), k -> new ArrayList<>()).add(record);
        }
        Map<String, Placement> result = new TreeMap<>();
        groups.forEach((subject, items) -> result.put(subject, place(items, config, maxWeakPoints)));
        return result;
    }
}
