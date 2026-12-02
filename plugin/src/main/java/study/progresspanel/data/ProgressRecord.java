package study.progresspanel.data;

/** One answer or exercise. date is YYYY-MM-DD or empty; level is junior, mid-senior, senior, specialist or empty. */
public record ProgressRecord(String subject, String section, String id, String date, String question,
                             String resultRaw, String result, String answer, String missing, String source,
                             String level) {
    public ProgressRecord withSubject(String newSubject) {
        return new ProgressRecord(newSubject, section, id, date, question, resultRaw, result, answer, missing, source, level);
    }

    public ProgressRecord withLevel(String newLevel) {
        return new ProgressRecord(subject, section, id, date, question, resultRaw, result, answer, missing, source, newLevel);
    }
}
