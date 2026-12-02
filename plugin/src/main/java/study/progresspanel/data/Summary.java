package study.progresspanel.data;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Counts only, never a grade. Mirrors summary.py. */
public final class Summary {
    public static final class Counts {
        private final int[] byCategory = new int[Contract.CATEGORIES.size()];

        void add(String category) {
            byCategory[Contract.CATEGORIES.indexOf(category)]++;
        }

        public int get(String category) {
            return byCategory[Contract.CATEGORIES.indexOf(category)];
        }

        public int total() {
            int sum = 0;
            for (int n : byCategory) {
                sum += n;
            }
            return sum;
        }
    }

    public final int totalRecords;
    public final int undatedRecords;
    public final Counts overall = new Counts();
    public final Map<String, Counts> bySubject = new TreeMap<>();
    public final Map<String, Counts> byMonth = new TreeMap<>();
    public final Map<String, Integer> unmappedResults = new LinkedHashMap<>();
    public final List<String> errors;

    public Summary(List<ProgressRecord> records, List<String> errors) {
        this.errors = List.copyOf(errors);
        this.totalRecords = records.size();
        int undated = 0;
        for (ProgressRecord record : records) {
            bySubject.computeIfAbsent(record.subject(), k -> new Counts()).add(record.result());
            overall.add(record.result());
            if (!record.date().isEmpty()) {
                byMonth.computeIfAbsent(record.date().substring(0, 7), k -> new Counts()).add(record.result());
            } else {
                undated++;
            }
            if (record.result().equals("unknown")) {
                unmappedResults.merge(record.resultRaw(), 1, Integer::sum);
            }
        }
        this.undatedRecords = undated;
    }

    private static String countsJson(Counts counts) {
        StringBuilder out = new StringBuilder("{");
        for (String category : Contract.CATEGORIES) {
            out.append(MiniJson.quote(category)).append(':').append(counts.get(category)).append(',');
        }
        return out.append("\"total\":").append(counts.total()).append('}').toString();
    }

    private static String mapJson(Map<String, Counts> map) {
        StringBuilder out = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Counts> entry : map.entrySet()) {
            out.append(first ? "" : ",").append(MiniJson.quote(entry.getKey())).append(':').append(countsJson(entry.getValue()));
            first = false;
        }
        return out.append('}').toString();
    }

    /** Same shape as the Python prototype's summary JSON, so the two can be compared. */
    public String toJson() {
        StringBuilder out = new StringBuilder("{");
        out.append("\"total_records\":").append(totalRecords);
        out.append(",\"undated_records\":").append(undatedRecords);
        out.append(",\"overall\":").append(countsJson(overall));
        out.append(",\"by_subject\":").append(mapJson(bySubject));
        out.append(",\"by_month\":").append(mapJson(byMonth));
        out.append(",\"unmapped_results\":{");
        boolean first = true;
        for (Map.Entry<String, Integer> entry : unmappedResults.entrySet()) {
            out.append(first ? "" : ",").append(MiniJson.quote(entry.getKey())).append(':').append(entry.getValue());
            first = false;
        }
        out.append("},\"errors\":[");
        for (int i = 0; i < errors.size(); i++) {
            out.append(i == 0 ? "" : ",").append(MiniJson.quote(errors.get(i)));
        }
        return out.append("]}").toString();
    }
}
