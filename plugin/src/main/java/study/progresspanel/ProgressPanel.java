package study.progresspanel;

import com.intellij.ide.util.PropertiesComponent;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.fileChooser.FileChooser;
import com.intellij.openapi.fileChooser.FileChooserDescriptor;
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.components.JBTextArea;
import com.intellij.ui.table.JBTable;
import study.progresspanel.data.Contract;
import study.progresspanel.data.DirectoryLoader;
import study.progresspanel.data.LevelModel;
import study.progresspanel.data.LevelReport;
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
import javax.swing.ToolTipManager;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.KeyboardFocusManager;
import java.awt.event.ActionListener;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The Study Progress tool window: pick a folder, see your level and counts by subject and by month. */
final class ProgressPanel extends JPanel implements Disposable {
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
                        Map<String, LevelModel.Placement> bySubject, String note) {}

    private final Project project;
    private final PropertiesComponent props = PropertiesComponent.getInstance();
    private final JBLabel sourceLabel = new JBLabel();
    private final JPanel content = new JPanel();
    private final List<JButton> buttons = new ArrayList<>();
    private volatile boolean disposed;

    ProgressPanel(Project project) {
        super(new BorderLayout());
        this.project = project;

        JPanel data = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        data.add(button("Choose folder...", "Pick the folder with your study data (subfolders are read too)", this::chooseFolder));
        data.add(button("Subject map...", "Pick a JSON file that merges subject names, e.g. {\"python basics\": \"Python\"}", this::chooseMap));
        data.add(button("Clear map", "Stop using the subject map", () -> {
            props.unsetValue(KEY_MAP);
            reload();
        }));
        data.add(button("Reload", "Read the folder again", this::reload));
        data.add(button("Help", "How to use this panel and how to prepare your data", () -> new HelpDialog(project).show()));
        JPanel rules = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        rules.add(button("Level rules...", "Pick a JSON file that changes the level rules (pass score, minimum answers, points)", this::chooseRules));
        rules.add(button("Default rules", "Go back to the built-in level rules", () -> {
            props.unsetValue(KEY_LEVELS);
            reload();
        }));
        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        data.setAlignmentX(Component.LEFT_ALIGNMENT);
        rules.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(data);
        top.add(rules);
        sourceLabel.setBorder(BorderFactory.createEmptyBorder(0, 10, 6, 10));
        sourceLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(sourceLabel);
        add(top, BorderLayout.NORTH);

        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBorder(BorderFactory.createEmptyBorder(4, 10, 10, 10));
        add(new JBScrollPane(content), BorderLayout.CENTER);
        reload();
    }

    private JButton button(String text, String tooltip, Runnable action) {
        JButton button = new JButton(text);
        button.setToolTipText(tooltip);
        button.addActionListener(e -> action.run());
        buttons.add(button);
        return button;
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
            if (owner != null && SwingUtilities.isDescendingFrom(owner, this)) {
                focus.clearFocusOwner();
            }
            for (JButton button : buttons) {
                button.setToolTipText(null);
                ToolTipManager.sharedInstance().unregisterComponent(button);
                for (ActionListener listener : button.getActionListeners()) {
                    button.removeActionListener(listener);
                }
            }
            buttons.clear();
            content.removeAll();
            removeAll();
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
            sourceLabel.setText("No folder chosen yet. Click \"Choose folder...\". Click \"Help\" to see how to prepare your data.");
            show(null);
            return;
        }
        sourceLabel.setText("Folder: " + dir + (mapPath == null ? "" : "   |   Subject map: " + mapPath)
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
            Summary summary = new Summary(records, result.errors());
            View view = new View(summary, config, LevelModel.place(records, config, FOCUS_OVERALL),
                    LevelModel.placeBySubject(records, config, FOCUS_PER_SUBJECT), notes.toString().strip());
            ApplicationManager.getApplication().invokeLater(() -> {
                if (!disposed) {
                    show(view);
                }
            }, ModalityState.any());
        });
    }

    private void show(View view) {
        content.removeAll();
        if (view != null) {
            Summary summary = view.summary();
            content.add(text(summary.totalRecords + " answers counted. Counts are not grades: "
                    + "the official score comes only from a measurement session."));
            content.add(Box.createVerticalStrut(6));
            addLevels(view);
            content.add(legend());
            content.add(block("Overall", tableBlock(table("", Map.of("all subjects", summary.overall)))));
            content.add(block("By subject", tableBlock(table("subject", summary.bySubject))));
            content.add(block("By month (dated answers only)", tableBlock(table("month", summary.byMonth))));
            StringBuilder notes = new StringBuilder();
            if (!view.note().isEmpty()) {
                notes.append(view.note()).append('\n');
            }
            if (summary.undatedRecords > 0) {
                notes.append(summary.undatedRecords).append(" answers have no date and are left out of the monthly table.\n");
            }
            if (!summary.unmappedResults.isEmpty()) {
                notes.append("Results not mapped (counted as unknown): ").append(String.join(", ", summary.unmappedResults.keySet())).append('\n');
            }
            for (String error : summary.errors) {
                notes.append("Could not read: ").append(error).append('\n');
            }
            if (notes.length() > 0) {
                content.add(Box.createVerticalStrut(8));
                content.add(text(notes.toString().strip()));
            }
        }
        content.revalidate();
        content.repaint();
    }

    // ---------- levels ----------

    private void addLevels(View view) {
        LevelModel.Placement overall = view.overall();
        LevelModel.Config config = view.config();

        JBLabel headline = new JBLabel(LevelReport.headline(overall, config));
        headline.setFont(headline.getFont().deriveFont(Font.BOLD, headline.getFont().getSize2D() + 4));
        headline.setAlignmentX(Component.LEFT_ALIGNMENT);
        headline.setBorder(BorderFactory.createEmptyBorder(6, 0, 4, 0));
        content.add(headline);
        content.add(text("Estimate from the answers in the folder, not an official assessment. " + config.describe()));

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
        content.add(block("Levels (general)", tableBlock(plainTable(new String[]{"level", "answers", "score", "status"}, ladder))));

        List<String> steps = LevelReport.nextSteps(overall, config);
        if (!steps.isEmpty()) {
            content.add(text(String.join("\n", steps)));
        }
        if (!overall.weakPoints().isEmpty()) {
            StringBuilder focus = new StringBuilder("What to work on first (general):");
            for (LevelModel.WeakPoint point : overall.weakPoints()) {
                focus.append("\n- ").append(LevelReport.weakPoint(point, true));
            }
            content.add(Box.createVerticalStrut(6));
            content.add(text(focus.toString()));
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
        content.add(block("Levels by subject", tableBlock(plainTable(new String[]{"subject", "level", "next level", "what is missing"}, rows))));
        if (bySubjectFocus.length() > 0) {
            content.add(Box.createVerticalStrut(6));
            content.add(text("What to work on, by subject:\n" + bySubjectFocus));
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
