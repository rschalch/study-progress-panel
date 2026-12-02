package study.progresspanel.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A catalog is a plan of fixed questions: a markdown table with the columns "Nº" (slot code), "ID", "Nível" (level),
 * "Matéria" (subject) and optionally "Pergunta" (question) and "Refeitas" (IDs of later tries of the same question,
 * comma separated, the last one is the latest). Each row is one slot; answers are matched to it by ID.
 */
public final class Catalog {
    private Catalog() {}

    /** One question of the plan. retries: IDs that redo the same question after the first try (oldest first). */
    public record Slot(String subject, String tier, String code, String id, String question, List<String> retries) {}

    private static int find(List<String> headers, String... names) {
        for (int i = 0; i < headers.size(); i++) {
            String header = headers.get(i).strip().toLowerCase(Locale.ROOT);
            for (String name : names) {
                if (header.equals(name)) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static String cell(List<String> row, int index) {
        return index < 0 || index >= row.size() ? "" : Readers.clean(row.get(index));
    }

    /** Slots of every catalog table in a markdown file; tables without the catalog columns are ignored. */
    public static List<Slot> markdown(Path path) throws IOException {
        List<Slot> slots = new ArrayList<>();
        for (Readers.Table table : Readers.markdownTables(Files.readString(path).lines().toList())) {
            List<String> headers = table.headers();
            int code = find(headers, "n\u00ba", "n\u00b0", "nr", "no", "n.\u00ba");
            int id = find(headers, "id", "c\u00f3digo", "codigo", "code");
            int level = find(headers, "n\u00edvel", "nivel", "level");
            int subject = find(headers, "mat\u00e9ria", "materia", "subject");
            int question = find(headers, "pergunta", "question");
            int retries = find(headers, "refeitas", "retries");
            if (code < 0 || id < 0 || level < 0 || subject < 0) {
                continue;
            }
            for (List<String> row : table.rows()) {
                String tier = Contract.normalizeLevel(cell(row, level));
                String slotId = cell(row, id);
                if (tier.isEmpty() || slotId.isEmpty()) {
                    continue;
                }
                List<String> again = new ArrayList<>();
                for (String part : cell(row, retries).split(",")) {
                    if (!part.isBlank()) {
                        again.add(part.strip());
                    }
                }
                slots.add(new Slot(cell(row, subject), tier, cell(row, code), slotId, cell(row, question), List.copyOf(again)));
            }
        }
        return slots;
    }
}
