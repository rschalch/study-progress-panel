package study.progresspanel.data;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Command-line entry, used to compare the Java reader with the Python prototype: Cli <folder> [subject-map.json]. */
public final class Cli {
    private Cli() {}

    public static void main(String[] args) throws Exception {
        Map<String, String> map = args.length > 1 ? DirectoryLoader.readSubjectMap(Path.of(args[1])) : null;
        DirectoryLoader.Result result = DirectoryLoader.load(Path.of(args[0]), map);
        System.out.println(new Summary(result.records(), result.errors()).toJson());
    }
}
