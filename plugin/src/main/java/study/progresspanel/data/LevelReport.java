package study.progresspanel.data;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Words shown in the panel for a LevelModel.Placement. */
public final class LevelReport {
    private LevelReport() {}

    public static String name(String tier) {
        return LevelModel.NAMES.get(tier);
    }

    private static String pct(double score) {
        return String.format(Locale.ROOT, "%.0f%%", score * 100);
    }

    /** Short label for tables. */
    public static String label(LevelModel.Placement p) {
        return switch (p.status()) {
            case NO_LEVEL_DATA -> "no level data";
            case NOT_ENOUGH_DATA -> "not enough data";
            case BELOW_JUNIOR -> "below Junior";
            case PLACED, TOP -> name(p.level());
        };
    }

    public static String headline(LevelModel.Placement p, LevelModel.Config config) {
        LevelModel.TierResult junior = p.tiers().get(0);
        return switch (p.status()) {
            case NO_LEVEL_DATA -> "No level yet: none of the answers has a level tag (junior, mid-senior, senior or specialist). "
                    + "Add a \"level\" column to your data. See Help.";
            case NOT_ENOUGH_DATA -> String.format(Locale.ROOT,
                    "Not enough data to place a level: Junior needs %d answers tagged junior (you have %d).",
                    config.minAnswersPerTier(), junior.answers());
            case BELOW_JUNIOR -> String.format(Locale.ROOT,
                    "Below Junior for now: %s on junior-level answers, %s needed.", pct(junior.score()), pct(config.passScore()));
            case PLACED -> "Level: " + name(p.level());
            case TOP -> "Level: " + name(p.level()) + " (the top level)";
        };
    }

    /** What is missing for the next tier, one sentence per line. Empty when there is no next tier. */
    public static List<String> nextSteps(LevelModel.Placement p, LevelModel.Config config) {
        List<String> lines = new ArrayList<>();
        if (p.nextTier() == null) {
            return lines;
        }
        LevelModel.TierResult next = p.tiers().get(LevelModel.TIERS.indexOf(p.nextTier()));
        String name = name(p.nextTier());
        lines.add(String.format(Locale.ROOT, "To reach %s: score %s or more on %s-level answers (now %s on %d answers).",
                name, pct(config.passScore()), p.nextTier(), pct(next.score()), next.answers()));
        if (next.answers() < config.minAnswersPerTier()) {
            lines.add(String.format(Locale.ROOT, "You need at least %d answers at this level and have %d.",
                    config.minAnswersPerTier(), next.answers()));
        }
        if (p.moreAnswersNeeded() > 0) {
            lines.add(String.format(Locale.ROOT, "About %d more right answers at the %s level would be enough.",
                    p.moreAnswersNeeded(), p.nextTier()));
        }
        return lines;
    }

    /** One line for the by-subject table. */
    public static String gap(LevelModel.Placement p, LevelModel.Config config) {
        if (p.status() == LevelModel.Status.NO_LEVEL_DATA) {
            return "tag answers with a level";
        }
        if (p.nextTier() == null) {
            return "-";
        }
        LevelModel.TierResult next = p.tiers().get(LevelModel.TIERS.indexOf(p.nextTier()));
        return String.format(Locale.ROOT, "%s: %s of %s on %d answers, about %d more right answers",
                name(p.nextTier()), pct(next.score()), pct(config.passScore()), next.answers(), p.moreAnswersNeeded());
    }

    public static String weakPoint(LevelModel.WeakPoint w, boolean withSubject) {
        String text = !w.question().isEmpty() ? w.question() : (!w.id().isEmpty() ? w.id() : "(no text)");
        StringBuilder out = new StringBuilder("[").append(w.tier()).append("] ");
        if (withSubject) {
            out.append(w.subject()).append(": ");
        }
        out.append(text).append(" - ").append(w.result());
        if (!w.missing().isEmpty()) {
            out.append(" (missing: ").append(w.missing()).append(')');
        }
        return out.toString();
    }
}
