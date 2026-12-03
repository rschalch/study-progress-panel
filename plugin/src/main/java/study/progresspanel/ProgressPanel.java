package study.progresspanel;

import com.intellij.icons.AllIcons;
import com.intellij.ide.util.PropertiesComponent;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.actionSystem.ActionGroup;
import com.intellij.openapi.actionSystem.ActionManager;
import com.intellij.openapi.actionSystem.ActionToolbar;
import com.intellij.openapi.actionSystem.DefaultActionGroup;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.fileChooser.FileChooser;
import com.intellij.openapi.fileChooser.FileChooserDescriptor;
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory;
import com.intellij.openapi.project.DumbAwareAction;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.ui.JBColor;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.components.JBTabbedPane;
import com.intellij.ui.components.JBTextArea;
import com.intellij.ui.table.JBTable;
import study.progresspanel.data.Contract;
import study.progresspanel.data.DirectoryLoader;
import study.progresspanel.data.LevelModel;
import study.progresspanel.data.LevelReport;
import study.progresspanel.data.PathModel;
import study.progresspanel.data.ProgressRecord;
import study.progresspanel.data.Summary;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.KeyboardFocusManager;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The Study Progress tool window: pick a folder, see your level and counts by subject and by month. */
final class ProgressPanel implements Disposable {
    private static final String KEY_DIR = "study.progresspanel.directory";
    private static final String KEY_MAP = "study.progresspanel.subjectMap";
    private static final String KEY_LEVELS = "study.progresspanel.levelRules";
    private static final int FOCUS_OVERALL = 8;
    private static final int FOCUS_PER_SUBJECT = 3;
    private static final Color[] COLORS = {
            new Color(0x2e9e5b), new Color(0x8fcf6a), new Color(0xe0b43a),
            new Color(0xd9534f), new Color(0x9b7bd1), new Color(0x8a8f98)};

    /** Everything computed off the UI thread. */
    private record View(Summary summary, LevelModel.Config config, LevelModel.Placement overall,
                        Map<String, LevelModel.Placement> bySubject, String note, PathModel.Report path,
                        PathModel.Timeline timeline) {}

    private final Project project;
    private final PropertiesComponent props = PropertiesComponent.getInstance();
    private final JBLabel sourceLabel = new JBLabel();
    private final JBLabel detailLabel = new JBLabel();
    private final JPanel body = new JPanel(new BorderLayout());
    private JBTabbedPane tabs;
    private volatile boolean disposed;
    // The component shown in the tool window. This class is NOT a component itself: nothing of this plugin should be an
    // object of the IDE's Swing tree (see UiCleanup).
    private final JPanel root = new JPanel(new BorderLayout());

    ProgressPanel(Project project) {
        this.project = project;

        // No buttons here: the actions are one IDE toolbar at the top left (see toolbarActions()); the panel only
        // shows where the data comes from.
        ActionToolbar toolbar = ActionManager.getInstance().createActionToolbar("StudyProgressPanel", toolbarActions(), true);
        toolbar.setTargetComponent(root);
        JPanel labels = new JPanel(new GridLayout(0, 1)); // one label per row; long paths get "..." instead of overflowing
        labels.setBorder(BorderFactory.createEmptyBorder(2, 10, 6, 10));
        detailLabel.setForeground(JBColor.GRAY);
        labels.add(sourceLabel);
        labels.add(detailLabel);
        JPanel top = new JPanel(new BorderLayout());
        top.add(toolbar.getComponent(), BorderLayout.NORTH);
        top.add(labels, BorderLayout.CENTER);
        root.add(top, BorderLayout.NORTH);

        root.add(body, BorderLayout.CENTER);
        reload();
    }

    JComponent component() {
        return root;
    }

    /**
     * The toolbar actions: three icons, then a gear drop-down with the rarely used ones. Built with the IDE's own
     * action classes and icons, so no class of this plugin ends up inside the IDE's icon caches (see PanelIcon).
     * The text of each action is also its tooltip.
     */
    private ActionGroup toolbarActions() {
        DefaultActionGroup more = new DefaultActionGroup("More", true);
        more.getTemplatePresentation().setIcon(AllIcons.General.Gear);
        more.add(DumbAwareAction.create("Subject map...", e -> chooseMap()));
        more.add(DumbAwareAction.create("Clear map", e -> {
            props.unsetValue(KEY_MAP);
            reload();
        }));
        more.addSeparator();
        more.add(DumbAwareAction.create("Level rules...", e -> chooseRules()));
        more.add(DumbAwareAction.create("Default rules", e -> {
            props.unsetValue(KEY_LEVELS);
            reload();
        }));

        DefaultActionGroup bar = new DefaultActionGroup();
        bar.add(DumbAwareAction.create("Choose folder...", AllIcons.Nodes.Folder, e -> chooseFolder()));
        bar.add(DumbAwareAction.create("Reload", AllIcons.Actions.Refresh, e -> reload()));
        bar.add(DumbAwareAction.create("Help", AllIcons.Actions.Help, e -> new HelpDialog(project).show()));
        bar.add(more);
        return bar;
    }

    /**
     * Called when the tool window content is disposed (for example when the plugin is updated without a restart).
     * Releases everything the IDE could keep pointing at, so the old plugin classes can be unloaded.
     */
    @Override
    public void dispose() {
        disposed = true;
        Runnable cleanup = () -> {
            KeyboardFocusManager focus = KeyboardFocusManager.getCurrentKeyboardFocusManager();
            Component owner = focus.getFocusOwner();
            if (owner != null && SwingUtilities.isDescendingFrom(owner, root)) {
                focus.clearFocusOwner();
            }
            tabs = null;
            UiCleanup.strip(root); // takes the whole tree apart, see UiCleanup
        };
        if (SwingUtilities.isEventDispatchThread()) {
            cleanup.run();
        } else {
            SwingUtilities.invokeLater(cleanup);
        }
    }

    private void chooseFolder() {
        FileChooserDescriptor descriptor = FileChooserDescriptorFactory.createSingleFolderDescriptor();
        descriptor.setTitle("Folder with your study data");
        VirtualFile chosen = FileChooser.chooseFile(descriptor, project, null);
        if (chosen != null) {
            props.setValue(KEY_DIR, chosen.getPath());
            reload();
        }
    }

    private void chooseMap() {
        FileChooserDescriptor descriptor = FileChooserDescriptorFactory.createSingleFileDescriptor("json");
        descriptor.setTitle("Subject map (JSON file)");
        VirtualFile chosen = FileChooser.chooseFile(descriptor, project, null);
        if (chosen != null) {
            props.setValue(KEY_MAP, chosen.getPath());
            reload();
        }
    }

    private void chooseRules() {
        FileChooserDescriptor descriptor = FileChooserDescriptorFactory.createSingleFileDescriptor("json");
        descriptor.setTitle("Level rules (JSON file)");
        VirtualFile chosen = FileChooser.chooseFile(descriptor, project, null);
        if (chosen != null) {
            props.setValue(KEY_LEVELS, chosen.getPath());
            reload();
        }
    }

    private void reload() {
        String dir = props.getValue(KEY_DIR);
        String mapPath = props.getValue(KEY_MAP);
        String rulesPath = props.getValue(KEY_LEVELS);
        if (dir == null || dir.isBlank()) {
            sourceLabel.setText("No folder chosen yet.");
            detailLabel.setText("");
            show(null);
            return;
        }
        sourceLabel.setText("Folder: " + dir);
        detailLabel.setText("Subject map: " + (mapPath == null ? "none" : mapPath)
                + "   |   Level rules: " + (rulesPath == null ? "default" : rulesPath));
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            if (disposed) {
                return;
            }
            StringBuilder notes = new StringBuilder();
            Map<String, String> map = null;
            if (mapPath != null) {
                try {
                    map = DirectoryLoader.readSubjectMap(Path.of(mapPath));
                } catch (Exception e) {
                    notes.append("Could not read the subject map: ").append(e.getMessage()).append('\n');
                }
            }
            LevelModel.Config config = LevelModel.Config.defaults();
            if (rulesPath != null) {
                try {
                    config = LevelModel.Config.read(Path.of(rulesPath));
                } catch (Exception e) {
                    notes.append("Could not read the level rules (using the default rules): ").append(e.getMessage()).append('\n');
                }
            }
            DirectoryLoader.Result result = DirectoryLoader.load(Path.of(dir), map);
            List<ProgressRecord> records = result.records();
            boolean hasPlan = !result.catalog().isEmpty();
            // With a plan, the counts by subject use the subjects of the plan instead of the many section names in the files
            Summary summary = new Summary(hasPlan ? PathModel.withPlanSubjects(result.catalog(), records) : records, result.errors());
            View view = new View(summary, config, LevelModel.place(records, config, FOCUS_OVERALL),
                    LevelModel.placeBySubject(records, config, FOCUS_PER_SUBJECT), notes.toString().strip(),
                    hasPlan ? PathModel.compute(result.catalog(), records) : null,
                    hasPlan ? PathModel.timeline(result.catalog(), records) : null);
            ApplicationManager.getApplication().invokeLater(() -> {
                if (!disposed) {
                    show(view);
                }
            }, ModalityState.any());
        });
    }

    /** An empty page: a vertical stack with some air around it. */
    private static JPanel page() {
        JPanel page = new JPanel();
        page.setLayout(new BoxLayout(page, BoxLayout.Y_AXIS));
        page.setBorder(BorderFactory.createEmptyBorder(8, 10, 10, 10));
        return page;
    }

    private static JComponent scrolled(JPanel page) {
        // The page sits at the top of a wrapper: a short page must keep its natural height instead of being stretched
        // over the whole tab (BoxLayout would spread the extra height between the text blocks).
        JPanel top = new JPanel(new BorderLayout());
        top.add(page, BorderLayout.NORTH);
        JBScrollPane scroll = new JBScrollPane(top);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        return scroll;
    }

    private void show(View view) {
        String selected = tabs == null || tabs.getSelectedIndex() < 0 ? null : tabs.getTitleAt(tabs.getSelectedIndex());
        UiCleanup.strip(body); // not just removeAll(): the old pane may still be held by the JDK (see UiCleanup)
        tabs = null;
        if (view == null) {
            // text on top, the button right under it (a BorderLayout keeps both at the top; a plain BoxLayout
            // stretched the text and pushed the button to the bottom of the panel)
            JPanel empty = new JPanel(new BorderLayout(0, 8));
            empty.setBorder(BorderFactory.createEmptyBorder(8, 10, 10, 10));
            empty.add(text("Choose the folder with your study data to see your level and your counts. "
                    + "The question-mark icon at the top left explains how to prepare the data."), BorderLayout.NORTH);
            JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            JButton choose = new JButton("Choose folder...");
            choose.addActionListener(e -> chooseFolder());
            row.add(choose);
            empty.add(row, BorderLayout.CENTER);
            body.add(empty, BorderLayout.NORTH);
        } else {
            Summary summary = view.summary();
            // With a plan of fixed questions (a catalog) the Path tab is the level; the older tabs count answers
            // by a different rule and would show other numbers, so they only appear when there is no catalog.
            boolean hasPath = view.path() != null;
            JPanel level = page();
            JPanel subjects = page();
            JPanel plan = page();
            JPanel path = page();
            JPanel progress = page();
            if (hasPath) {
                addPath(view.path(), path);
                addProgress(view.timeline(), progress);
            } else {
                addLevels(view, level, subjects);
                addPlan(view, plan);
            }

            JPanel counts = page();
            counts.add(text(summary.totalRecords + " answers counted. Counts are not grades: "
                    + "the official score comes only from a measurement session."));
            if (hasPath) {
                counts.add(Box.createVerticalStrut(4));
                counts.add(text("The subjects are the ones of the plan. Answers whose question is not in the plan (step-back "
                        + "questions, other practice) are listed under \"" + PathModel.OUTSIDE + "\"."));
            }
            counts.add(Box.createVerticalStrut(6));
            counts.add(legend());
            counts.add(block("Overall", tableBlock(table("", Map.of("all subjects", summary.overall)))));
            counts.add(block("By subject", tableBlock(table("subject", summary.bySubject))));

            JPanel months = page();
            months.add(block("By month (dated answers only)", tableBlock(table("month", summary.byMonth))));
            if (summary.undatedRecords > 0) {
                months.add(Box.createVerticalStrut(8));
                months.add(text(summary.undatedRecords + " answers have no date and are left out of this table."));
            }

            StringBuilder notes = new StringBuilder();
            if (!view.note().isEmpty()) {
                notes.append(view.note()).append('\n');
            }
            if (!summary.unmappedResults.isEmpty()) {
                notes.append("Results not mapped (counted as unknown): ").append(String.join(", ", summary.unmappedResults.keySet())).append('\n');
            }
            for (String error : summary.errors) {
                notes.append("Could not read: ").append(error).append('\n');
            }

            JBTabbedPane pane = new JBTabbedPane();
            if (hasPath) {
                pane.addTab("Path", scrolled(path));
                pane.addTab("Progress", scrolled(progress));
            } else {
                pane.addTab("Level", scrolled(level));
                pane.addTab("Plan", scrolled(plan));
                pane.addTab("Levels by subject", scrolled(subjects));
            }
            pane.addTab("Counts", scrolled(counts));
            pane.addTab("By month", scrolled(months));
            if (notes.length() > 0) {
                JPanel notesPage = page();
                notesPage.add(text(notes.toString().strip()));
                pane.addTab("Notes", scrolled(notesPage));
            }
            for (int i = 0; i < pane.getTabCount(); i++) { // stay on the tab the user was reading
                if (pane.getTitleAt(i).equals(selected)) {
                    pane.setSelectedIndex(i);
                }
            }
            tabs = pane;
            body.add(pane, BorderLayout.CENTER);
        }
        body.revalidate();
        body.repaint();
    }

    // ---------- path to Specialist ----------

    private static String shorten(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1).strip() + "\u2026";
    }

    private void addPath(PathModel.Report report, JPanel page) {
        JBLabel headline = new JBLabel(report.overallLevel() == null
                ? "No level yet" : "Level: " + LevelReport.name(report.overallLevel()));
        headline.setFont(headline.getFont().deriveFont(Font.BOLD, headline.getFont().getSize2D() + 4));
        headline.setAlignmentX(Component.LEFT_ALIGNMENT);
        headline.setBorder(BorderFactory.createEmptyBorder(6, 0, 4, 0));
        page.add(headline);

        int next = report.overallLevel() == null ? 0 : LevelModel.TIERS.indexOf(report.overallLevel()) + 1;
        StringBuilder summary = new StringBuilder(report.done() + " of " + report.slots() + " questions of the plan are done. ");
        if (next < LevelModel.TIERS.size()) {
            int missing = 0;
            for (PathModel.SubjectRow row : report.rows()) {
                PathModel.Cell cell = row.cells().get(next);
                missing += cell.total() - cell.done();
            }
            summary.append("To reach ").append(LevelReport.name(LevelModel.TIERS.get(next))).append(": ")
                    .append(missing).append(" more questions answered right, across the subjects.");
        } else {
            summary.append("Every question of every subject is done.");
        }
        page.add(text(summary.toString()));
        page.add(Box.createVerticalStrut(4));
        page.add(text("Each cell is the questions answered right out of the fixed questions of that level. A question counts "
                + "when its latest attempt is right or right with note. The overall level is the lowest level that every "
                + "subject has completed. This is a count of answers, not a grade."));

        List<Object[]> rows = new ArrayList<>();
        for (PathModel.SubjectRow row : report.rows()) {
            Object[] line = new Object[7];
            line[0] = row.subject();
            for (int i = 0; i < row.cells().size() && i < 4; i++) {
                PathModel.Cell cell = row.cells().get(i);
                line[i + 1] = cell.done() + "/" + cell.total();
            }
            line[5] = row.level() == null ? "-" : LevelReport.name(row.level());
            line[6] = row.working() == null ? "-" : LevelReport.name(row.working());
            rows.add(line);
        }
        page.add(block("Questions answered right, by subject and level", tableBlock(plainTable(
                new String[]{"subject", "Junior", "Mid-Senior", "Senior", "Specialist", "level", "working on"}, rows))));

        List<Object[]> open = new ArrayList<>();
        for (PathModel.OpenQuestion question : report.open()) {
            if (open.size() >= 25) {
                break;
            }
            open.add(new Object[]{question.subject(), LevelReport.name(question.tier()), question.result(),
                    question.id() + "  " + shorten(question.question(), 90)});
        }
        if (open.isEmpty()) {
            page.add(Box.createVerticalStrut(8));
            page.add(text("No question to redo at the level each subject is working on."));
        } else {
            page.add(block("To redo: asked, the latest attempt did not pass (level being worked on)", tableBlock(plainTable(
                    new String[]{"subject", "level", "result", "question"}, open))));
        }
    }

    private void addProgress(PathModel.Timeline timeline, JPanel page) {
        page.add(text("Questions done per subject as of the end of each month: how the Path tab grew over time. The last column "
                + "is today. Answers with no date cannot be placed in time: they have their own first column and are counted in "
                + "every later column as if they came first. New answers carry a date, so the months fill in from now on."));
        page.add(Box.createVerticalStrut(6));
        List<String> columns = new ArrayList<>();
        columns.add("subject");
        columns.add("last answer");
        for (String period : timeline.periods()) {
            columns.add(period.isEmpty() ? "undated" : period);
        }
        columns.add("of");
        List<Object[]> rows = new ArrayList<>();
        for (PathModel.TimelineRow row : timeline.rows()) {
            List<Object> line = new ArrayList<>();
            line.add(row.subject());
            line.add(row.lastAnswer().isEmpty() ? "-" : row.lastAnswer());
            line.addAll(row.done());
            line.add(row.total());
            rows.add(line.toArray());
        }
        page.add(block("Questions done, by subject and month", tableBlock(plainTable(columns.toArray(new String[0]), rows))));
    }

    // ---------- levels ----------

    private void addLevels(View view, JPanel level, JPanel subjects) {
        LevelModel.Placement overall = view.overall();
        LevelModel.Config config = view.config();

        JBLabel headline = new JBLabel(LevelReport.headline(overall, config));
        headline.setFont(headline.getFont().deriveFont(Font.BOLD, headline.getFont().getSize2D() + 4));
        headline.setAlignmentX(Component.LEFT_ALIGNMENT);
        headline.setBorder(BorderFactory.createEmptyBorder(6, 0, 4, 0));
        level.add(headline);
        level.add(text("Estimate from the answers in the folder, not an official assessment. " + config.describe()));

        List<Object[]> ladder = new ArrayList<>();
        int reached = overall.level() == null ? -1 : LevelModel.TIERS.indexOf(overall.level());
        for (int i = 0; i < overall.tiers().size(); i++) {
            LevelModel.TierResult tier = overall.tiers().get(i);
            String status;
            if (i <= reached) {
                status = "reached";
            } else if (!tier.enoughData()) {
                status = "not enough data (" + tier.answers() + " of " + config.minAnswersPerTier() + ")";
            } else if (!tier.passed()) {
                status = "score too low";
            } else {
                status = "passed, but a lower level is not reached";
            }
            ladder.add(new Object[]{LevelReport.name(tier.tier()), tier.answers(),
                    tier.answers() == 0 ? "-" : percent(tier.score()), status});
        }
        level.add(block("Levels (general)", tableBlock(plainTable(new String[]{"level", "answers", "score", "status"}, ladder))));

        List<String> steps = LevelReport.nextSteps(overall, config);
        if (!steps.isEmpty()) {
            level.add(text(String.join("\n", steps)));
        }
        if (!overall.weakPoints().isEmpty()) {
            StringBuilder focus = new StringBuilder("What to work on first (general):");
            for (LevelModel.WeakPoint point : overall.weakPoints()) {
                focus.append("\n- ").append(LevelReport.weakPoint(point, true));
            }
            level.add(Box.createVerticalStrut(6));
            level.add(text(focus.toString()));
        }

        List<Object[]> rows = new ArrayList<>();
        StringBuilder bySubjectFocus = new StringBuilder();
        for (Map.Entry<String, LevelModel.Placement> entry : view.bySubject().entrySet()) {
            LevelModel.Placement p = entry.getValue();
            rows.add(new Object[]{entry.getKey(), LevelReport.label(p), p.nextTier() == null ? "-" : LevelReport.name(p.nextTier()),
                    LevelReport.gap(p, config)});
            if (!p.weakPoints().isEmpty()) {
                bySubjectFocus.append(bySubjectFocus.length() == 0 ? "" : "\n\n").append(entry.getKey())
                        .append(" (to reach ").append(LevelReport.name(p.nextTier())).append("):");
                for (LevelModel.WeakPoint point : p.weakPoints()) {
                    bySubjectFocus.append("\n- ").append(LevelReport.weakPoint(point, false));
                }
            }
        }
        subjects.add(block("Levels by subject", tableBlock(plainTable(new String[]{"subject", "level", "next level", "what is missing"}, rows))));
        if (bySubjectFocus.length() > 0) {
            subjects.add(Box.createVerticalStrut(6));
            subjects.add(text("What to work on, by subject:\n" + bySubjectFocus));
        }
    }

    // ---------- plan ----------

    /** The way from Junior to Specialist: for each level, how many more right answers it needs, with a running total. */
    private void addPlan(View view, JPanel plan) {
        LevelModel.Config config = view.config();
        List<LevelModel.PlanStep> steps = LevelModel.plan(view.overall(), config);
        plan.add(text("How many more right answers each level needs, counted at that level. It is a minimum: it counts every "
                + "new answer as fully right, so expect to need more. A level counts only when every level below it is "
                + "reached too, so \"total from now\" adds the levels up. " + config.describe()));
        plan.add(Box.createVerticalStrut(6));

        List<Object[]> rows = new ArrayList<>();
        StringBuilder empty = new StringBuilder();
        boolean lowerReached = true;
        for (LevelModel.PlanStep step : steps) {
            String status;
            if (step.reached()) {
                status = "reached";
            } else if (step.rightAnswersNeeded() == 0 && !lowerReached) {
                status = "enough here, waiting for the level below";
            } else {
                status = "to do";
            }
            lowerReached = step.reached();
            rows.add(new Object[]{LevelReport.name(step.tier()), status, step.answers(),
                    step.answers() == 0 ? "-" : percent(step.score()),
                    step.reached() ? "-" : step.rightAnswersNeeded(),
                    step.reached() ? "-" : step.totalFromNow()});
            if (!step.reached() && step.answers() == 0) {
                empty.append(empty.length() == 0 ? "" : "\n").append("No answers at the ").append(LevelReport.name(step.tier()))
                        .append(" level yet: those questions still have to be asked.");
            }
        }
        plan.add(block("From Junior to Specialist", tableBlock(plainTable(
                new String[]{"level", "status", "answers now", "score now", "right answers still needed", "total from now"}, rows))));
        if (empty.length() > 0) {
            plan.add(Box.createVerticalStrut(8));
            plan.add(text(empty.toString()));
        }
    }

    private static String percent(double score) {
        return String.format(Locale.ROOT, "%.0f%%", score * 100);
    }

    // ---------- building blocks ----------

    private static JComponent text(String message) {
        JBTextArea area = new JBTextArea(message);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setOpaque(false);
        area.setAlignmentX(Component.LEFT_ALIGNMENT);
        return area;
    }

    private static JComponent legend() {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 2));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        for (int i = 0; i < Contract.CATEGORIES.size(); i++) {
            JBLabel label = new JBLabel(Contract.CATEGORIES.get(i));
            label.setForeground(COLORS[i]);
            row.add(label);
        }
        return row;
    }

    private static JComponent tableBlock(JTable table) {
        JPanel body = new JPanel(new BorderLayout());
        body.add(table.getTableHeader(), BorderLayout.NORTH);
        body.add(table, BorderLayout.CENTER);
        return body;
    }

    private static JComponent block(String title, JComponent body) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        JBLabel heading = new JBLabel(title);
        heading.setFont(heading.getFont().deriveFont(Font.BOLD));
        heading.setBorder(BorderFactory.createEmptyBorder(10, 0, 4, 0));
        panel.add(heading, BorderLayout.NORTH);
        panel.add(body, BorderLayout.CENTER);
        panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, panel.getPreferredSize().height));
        return panel;
    }

    private static JTable plainTable(String[] columns, List<Object[]> rows) {
        DefaultTableModel model = new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        rows.forEach(model::addRow);
        JBTable table = new JBTable(model);
        table.setRowHeight(22);
        table.setShowGrid(false);
        table.getColumnModel().getColumn(0).setPreferredWidth(160);
        return table;
    }

    private static JTable table(String firstColumn, Map<String, Summary.Counts> rows) {
        String[] names = new String[Contract.CATEGORIES.size() + 3];
        names[0] = firstColumn;
        names[1] = "n";
        for (int i = 0; i < Contract.CATEGORIES.size(); i++) {
            names[2 + i] = Contract.CATEGORIES.get(i).replace("right_with_note", "right+note");
        }
        names[names.length - 1] = "";
        DefaultTableModel model = new DefaultTableModel(names, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        for (Map.Entry<String, Summary.Counts> entry : rows.entrySet()) {
            Object[] row = new Object[names.length];
            int[] counts = new int[Contract.CATEGORIES.size()];
            row[0] = entry.getKey();
            row[1] = entry.getValue().total();
            for (int i = 0; i < counts.length; i++) {
                counts[i] = entry.getValue().get(Contract.CATEGORIES.get(i));
                row[2 + i] = counts[i];
            }
            row[row.length - 1] = counts;
            model.addRow(row);
        }
        JBTable table = new JBTable(model);
        table.setRowHeight(22);
        table.setShowGrid(false);
        table.getColumnModel().getColumn(names.length - 1).setCellRenderer(new BarRenderer());
        table.getColumnModel().getColumn(names.length - 1).setPreferredWidth(180);
        table.getColumnModel().getColumn(0).setPreferredWidth(200);
        return table;
    }

    private static final class BarRenderer extends JComponent implements TableCellRenderer {
        private int[] counts = new int[0];

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focus, int row, int column) {
            counts = value instanceof int[] array ? array : new int[0];
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            int total = 0;
            for (int n : counts) {
                total += n;
            }
            if (total == 0) {
                return;
            }
            int width = getWidth() - 8;
            int x = 4;
            for (int i = 0; i < counts.length; i++) {
                int w = (int) Math.round((double) width * counts[i] / total);
                g.setColor(COLORS[i]);
                g.fillRect(x, 5, w, getHeight() - 10);
                x += w;
            }
        }
    }
}
