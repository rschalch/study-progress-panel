package study.progresspanel.data;

import java.nio.file.Path;

/** Prints the path to Specialist as text, to check the panel's numbers without the IDE: PathCli <folder>. */
public final class PathCli {
    private PathCli() {}

    public static void main(String[] args) {
        DirectoryLoader.Result result = DirectoryLoader.load(Path.of(args[0]), null);
        PathModel.Report report = PathModel.compute(result.catalog(), result.records());
        System.out.printf("slots %d, counted %d, overall level %s, errors %d%n",
                report.slots(), report.done(), report.overallLevel(), result.errors().size());
        for (PathModel.SubjectRow row : report.rows()) {
            StringBuilder line = new StringBuilder(String.format("%-28s", row.subject()));
            for (PathModel.Cell cell : row.cells()) {
                line.append(String.format(" %s %2d/%d (open %d)", cell.tier().substring(0, 3), cell.done(), cell.total(), cell.open()));
            }
            System.out.println(line + "  level=" + row.level() + " working=" + row.working());
        }
        System.out.println("open questions: " + report.open().size());
        PathModel.Timeline timeline = PathModel.timeline(result.catalog(), result.records());
        System.out.println("progress periods: " + timeline.periods().stream().map(p -> p.isEmpty() ? "undated" : p).toList());
        for (PathModel.TimelineRow row : timeline.rows()) {
            System.out.printf("%-28s last=%-10s done=%s of %d%n", row.subject(), row.lastAnswer().isEmpty() ? "-" : row.lastAnswer(), row.done(), row.total());
        }
        java.util.Map<String, Integer> bySubject = new java.util.TreeMap<>();
        for (ProgressRecord r : PathModel.withPlanSubjects(result.catalog(), result.records())) {
            bySubject.merge(r.subject(), 1, Integer::sum);
        }
        System.out.println("answers by subject: " + bySubject);
    }
}
