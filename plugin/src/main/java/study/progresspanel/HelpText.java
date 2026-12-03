package study.progresspanel;

import study.progresspanel.data.Contract;
import study.progresspanel.data.LevelModel;

import java.util.List;
import java.util.Map;

/** The text of the Help dialog. Built from the data contract, so it always matches what the reader accepts. */
public final class HelpText {
    private HelpText() {}

    public static final String GUIDE_URL = "https://github.com/rschalch/study-progress-panel/blob/main/DATA-FORMAT.md";

    private static String join(Iterable<String> items) {
        StringBuilder out = new StringBuilder();
        for (String item : items) {
            out.append(out.length() == 0 ? "" : ", ").append("<code>").append(item).append("</code>");
        }
        return out.toString();
    }

    public static String html() {
        StringBuilder h = new StringBuilder("<html><body>");
        h.append("<h2>Study Progress Panel</h2>")
         .append("<p>Shows how your answers went, by subject and over time. It reads the files in a folder you choose. ")
         .append("It only <b>counts</b>: it never turns the counts into a grade.</p>");

        h.append("<h3>Quick start</h3><ol>")
         .append("<li>Click the <b>folder icon</b> (<b>Choose folder...</b>) at the top left of this panel and pick the folder with your data. Subfolders are read too.</li>")
         .append("<li>Read the tables. Click the <b>refresh icon</b> (<b>Reload</b>) after you change a file.</li>")
         .append("<li>Optional: open the <b>gear menu</b> (the last icon at the top left) and use <b>Subject map...</b> to merge subject names that mean the same thing.</li></ol>");

        h.append("<h3>The icons and the menu</h3>")
         .append("<p>A row of icons sits at the top left of the panel: folder, refresh, question mark and a gear. The gear menu holds the rarely used actions.</p>")
         .append("<table cellpadding=\"3\">")
         .append("<tr><td><b>Choose folder...</b></td><td>Folder icon. Pick the folder to read. The panel remembers it.</td></tr>")
         .append("<tr><td><b>Reload</b></td><td>Refresh icon. Read the folder again.</td></tr>")
         .append("<tr><td><b>Help</b></td><td>Question-mark icon. This window.</td></tr>")
         .append("<tr><td><b>Subject map...</b></td><td>Gear menu. Pick a small JSON file that renames subjects, for example ")
         .append("<code>{\"python basics\": \"Python\"}</code>. Names are matched ignoring upper and lower case.</td></tr>")
         .append("<tr><td><b>Clear map</b></td><td>Gear menu. Stop using the subject map.</td></tr>")
         .append("<tr><td><b>Level rules...</b></td><td>Gear menu. Pick a JSON file that changes the level rules (pass score, minimum answers, points).</td></tr>")
         .append("<tr><td><b>Default rules</b></td><td>Gear menu. Go back to the built-in level rules.</td></tr></table>");

        h.append("<h3>Reading the panel</h3>")
         .append("<p>The panel has tabs: <b>Path</b> (only when the folder has a plan of fixed questions, see below: your level and what is done in each subject), <b>Level</b> (your level in general and what to work on), <b>Plan</b> (the way from Junior to Specialist: how many more right answers each level needs), <b>Levels by subject</b>, ")
         .append("<b>Counts</b> (the tables <b>Overall</b> and <b>By subject</b>), <b>By month</b> (only rows that have a date) ")
         .append("and, only when there is something to tell you, <b>Notes</b>. The panel stays on the tab you were reading when you reload. ")
         .append("In the count tables, each row shows the number of answers (<code>n</code>), the count of each result, and a coloured bar with the same proportions.</p><ul>")
         .append("<li><code>right</code>: answered correctly.</li>")
         .append("<li><code>right+note</code>: correct, but with a caveat or with help (called <code>right_with_note</code> in the result-words table below).</li>")
         .append("<li><code>partial</code>: partly right.</li>")
         .append("<li><code>wrong</code>: wrong, or \"did not know\".</li>")
         .append("<li><code>forgot</code>: knew it, but forgot.</li>")
         .append("<li><code>unknown</code>: the result word was not recognised (it is listed under the tables).</li></ul>");

        h.append("<h3>What your data needs</h3>")
         .append("<p>Each row is one answer or exercise. The only required column is <b>result</b>; the others are optional. ")
         .append("Header names are matched ignoring upper and lower case, in Portuguese or English.</p><table cellpadding=\"3\">");
        for (Contract.Field field : Contract.FIELDS.values()) {
            h.append("<tr><td><b><code>").append(field.name()).append("</code></b>")
             .append(field.required() ? " (required)" : "").append("</td><td>")
             .append(join(field.aliases())).append("</td></tr>");
        }
        h.append("</table>");

        h.append("<h3>Files it can read</h3><ul>")
         .append("<li>Markdown tables (<code>.md</code>), CSV, TSV, JSON, JSON Lines and Excel (<code>.xlsx</code>).</li>")
         .append("<li>Files with another name, or none (<code>.txt</code>, <code>.dat</code>): the panel tries each format in turn.</li>")
         .append("<li>Hidden folders and binary files are skipped. A file it cannot read is listed under the tables, and the others still load.</li></ul>");

        h.append("<h3>Result words</h3><p>The start of the text decides the category, ignoring case. The first match wins.</p><table cellpadding=\"3\">");
        for (Map.Entry<String, List<String>> entry : Contract.resultWords().entrySet()) {
            h.append("<tr><td><b><code>").append(entry.getKey()).append("</code></b></td><td>")
             .append(join(entry.getValue())).append("</td></tr>");
        }
        h.append("<tr><td><b><code>unknown</code></b></td><td>anything else</td></tr></table>");

        LevelModel.Config rules = LevelModel.Config.defaults();
        h.append("<h3>Levels: Junior, Mid-Senior, Senior, Specialist</h3>")
         .append("<p>The panel estimates your level in general and in each subject. It is an <b>estimate</b> from the data in the folder, ")
         .append("not an official assessment. It needs a <code>level</code> value on each answer (")
         .append(join(LevelModel.TIERS)).append("), because easy questions answered right do not make anyone Senior. ")
         .append("Answers with no level are never used to place a level, and nothing is guessed.</p>")
         .append("<p><b>Level file.</b> If your answers have no level column, keep the levels in a separate file: a table with an ")
         .append("<code>id</code> column and a <code>level</code> column and no result column (Markdown, CSV or TSV). ")
         .append("The panel matches it to the answers by ID, so the files that hold your answers stay untouched. ")
         .append("A level written on the answer itself wins over the file. Each ID must be unique in the folder.</p>")
         .append("<p>").append(rules.describe()).append("</p>")
         .append("<p>For the next level the panel shows your score against the score needed, how many answers are still missing, ")
         .append("about how many more right answers would be enough, and the questions to work on (wrong, forgotten or partly right), ")
         .append("starting with the next level.</p>")
         .append("<p>To change the rules, write a JSON file such as <code>{\"pass_score\": 0.8, \"min_answers_per_tier\": 3}</code> ")
         .append("and pick it with <b>Level rules...</b>.</p>")
         .append("<p><b>Path (a plan of fixed questions).</b> If a Markdown file in the folder holds a table with the columns ")
         .append("<code>Nº</code>, <code>ID</code>, <code>Nível</code> and <code>Matéria</code> (and optionally <code>Pergunta</code> ")
         .append("and <code>Refeitas</code>, the IDs that redo the same question, the last one is the latest), each row is one fixed question. ")
         .append("The panel then shows a <b>Path</b> tab instead of Level, Plan and Levels by subject, and a <b>Progress</b> tab with the questions done per subject at the end of each month (answers without a date have their own column, counted first). The <b>Counts</b> tab then groups answers by the subjects of the plan, with the answers whose question is not in the plan under \"Outside the plan\". The Path tab: for each subject and level, how many ")
         .append("of its questions are answered right (the latest attempt must be right or right with note). A level is complete when all its ")
         .append("questions count in a subject, and the overall level is the lowest level that every subject completed. ")
         .append("Answers are matched to the plan by ID; questions that are not in the plan add nothing.</p>");

        h.append("<h3>Good to know</h3><ul>")
         .append("<li>A date must look like <code>2026-12-01</code> (an Excel date cell also works). Other text is ignored, ")
         .append("and the row is counted in the totals but left out of the monthly table.</li>")
         .append("<li>If a row has no subject, the panel uses the section heading in a Markdown file, or a question that starts with ")
         .append("<code>Subject: ...</code>. Otherwise the subject is <code>(no subject)</code>.</li></ul>")
         .append("<p>Full guide with examples: use the <b>Open full guide</b> button below.</p>");
        return h.append("</body></html>").toString();
    }
}
