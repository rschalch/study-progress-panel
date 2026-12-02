package study.progresspanel.data;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** What the panel needs from a source. Mirrors prototype/progress_data/contract.py. */
public final class Contract {
    private Contract() {}

    public record Field(String name, boolean required, String description, Set<String> aliases) {}

    public static final List<String> CATEGORIES =
            List.of("right", "right_with_note", "partial", "wrong", "forgot", "unknown");

    public static final Map<String, Field> FIELDS = new LinkedHashMap<>();

    static {
        add("result", true, "Outcome of one answer or exercise.", "result", "resultado", "outcome", "status", "score");
        add("subject", false, "Subject of the row.", "subject", "materia", "mat\u00e9ria", "topic", "area");
        add("date", false, "Day of the answer, YYYY-MM-DD.", "date", "data", "day", "dia");
        add("id", false, "Short code of the question.", "id", "code", "codigo", "c\u00f3digo");
        add("question", false, "The question or exercise text.", "question", "pergunta", "item", "exercise", "exerc\u00edcio");
        add("answer", false, "What was answered.", "answer", "resposta", "resposta dele", "his answer");
        add("missing", false, "What was missing or wrong.", "missing", "faltou", "notes", "note", "gap");
        add("level", false, "Difficulty of the question: junior, mid-senior, senior or specialist.",
                "level", "nivel", "n\u00edvel", "difficulty", "dificuldade", "tier", "seniority");
    }

    private static void add(String name, boolean required, String description, String... aliases) {
        FIELDS.put(name, new Field(name, required, description, new TreeSet<>(List.of(aliases))));
    }

    /** Result words (lowercase prefixes). The first rule that matches wins. */
    private static final String[][] RULES = {
            {"forgot", "esquec", "forgot"},
            {"right_with_note", "acerto com", "right with", "correct with", "pass with"},
            {"right", "acerto", "right", "correct", "pass", "ok"},
            {"partial", "parcial", "partial"},
            {"wrong", "erro", "wrong", "fail", "incorrect", "n\u00e3o soube", "nao soube", "dont know", "don't know"},
    };

    /** Category -> accepted word starts, in matching order (for the help text). */
    public static Map<String, List<String>> resultWords() {
        Map<String, List<String>> words = new LinkedHashMap<>();
        for (String[] rule : RULES) {
            words.put(rule[0], List.of(rule).subList(1, rule.length));
        }
        return words;
    }

    /** Level words (lowercase prefixes) per tier, lowest first. */
    private static final String[][] LEVEL_WORDS = {
            {"junior", "jun", "j\u00fanior", "jr"},
            {"mid-senior", "mid", "pleno", "intermediate", "intermedi\u00e1rio", "intermediario", "middle"},
            {"senior", "sen", "s\u00eanior", "sr"},
            {"specialist", "spec", "especialista", "expert", "staff", "principal"},
    };

    /** Returns junior, mid-senior, senior, specialist, or "" when the text is empty or not recognised. */
    public static String normalizeLevel(String raw) {
        String text = raw == null ? "" : raw.strip().toLowerCase(java.util.Locale.ROOT);
        if (text.isEmpty()) {
            return "";
        }
        for (String[] words : LEVEL_WORDS) {
            for (int i = 1; i < words.length; i++) {
                if (text.startsWith(words[i])) {
                    return words[0];
                }
            }
        }
        return "";
    }

    public static String normalizeResult(String raw) {
        String text = raw == null ? "" : raw.strip().toLowerCase(java.util.Locale.ROOT);
        for (String[] rule : RULES) {
            for (int i = 1; i < rule.length; i++) {
                if (text.startsWith(rule[i])) {
                    return rule[0];
                }
            }
        }
        return "unknown";
    }
}
