package study.progresspanel;

import com.intellij.ide.util.PropertiesComponent;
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
import study.progresspanel.data.Summary;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** The Study Progress tool window: pick a folder, see counts by subject and by month. */
final class ProgressPanel extends JPanel {
    private static final String KEY_DIR = "study.progresspanel.directory";
    private static final String KEY_MAP = "study.progresspanel.subjectMap";
    private static final Color[] COLORS = {
            new Color(0x2e9e5b), new Color(0x8fcf6a), new Color(0xe0b43a),
            new Color(0xd9534f), new Color(0x9b7bd1), new Color(0x8a8f98)};

    private final Project project;
    private final PropertiesComponent props = PropertiesComponent.getInstance();
    private final JBLabel sourceLabel = new JBLabel();
    private final JPanel content = new JPanel();

    ProgressPanel(Project project) {
        super(new BorderLayout());
        this.project = project;

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        buttons.add(button("Choose folder...", "Pick the folder with your study data (subfolders are read too)", this::chooseFolder));
        buttons.add(button("Subject map...", "Pick a JSON file that merges subject names, e.g. {\"python basics\": \"Python\"}", this::chooseMap));
        buttons.add(button("Clear map", "Stop using the subject map", () -> {
            props.unsetValue(KEY_MAP);
            reload();
        }));
        buttons.add(button("Reload", "Read the folder again", this::reload));
        buttons.add(button("Help", "How to use this panel and how to prepare your data", () -> new HelpDialog(project).show()));
        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.add(buttons);
        sourceLabel.setBorder(BorderFactory.createEmptyBorder(0, 10, 6, 10));
        top.add(sourceLabel);
        add(top, BorderLayout.NORTH);

        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBorder(BorderFactory.createEmptyBorder(4, 10, 10, 10));
        add(new JBScrollPane(content), BorderLayout.CENTER);
        reload();
    }

    private static JButton button(String text, String tooltip, Runnable action) {
        JButton button = new JButton(text);
        button.setToolTipText(tooltip);
        button.addActionListener(e -> action.run());
        return button;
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

    private void reload() {
        String dir = props.getValue(KEY_DIR);
        String mapPath = props.getValue(KEY_MAP);
        if (dir == null || dir.isBlank()) {
            sourceLabel.setText("No folder chosen yet. Click \"Choose folder...\". See DATA-FORMAT.md for the accepted data.");
            show(null, null);
            return;
        }
        sourceLabel.setText("Folder: " + dir + (mapPath == null ? "" : "   |   Subject map: " + mapPath));
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            Summary summary;
            String mapError = null;
            try {
                Map<String, String> map = mapPath == null ? null : DirectoryLoader.readSubjectMap(Path.of(mapPath));
                DirectoryLoader.Result result = DirectoryLoader.load(Path.of(dir), map);
                summary = new Summary(result.records(), result.errors());
            } catch (Exception e) {
                mapError = "Could not read the subject map: " + e.getMessage();
                DirectoryLoader.Result result = DirectoryLoader.load(Path.of(dir), null);
                summary = new Summary(result.records(), result.errors());
            }
            Summary done = summary;
            String note = mapError;
            ApplicationManager.getApplication().invokeLater(() -> show(done, note), ModalityState.any());
        });
    }

    private void show(Summary summary, String extraNote) {
        content.removeAll();
        if (summary != null) {
            content.add(text(summary.totalRecords + " answers counted. These are counts, not grades: "
                    + "the official score comes only from a measurement session."));
            content.add(Box.createVerticalStrut(8));
            content.add(legend());
            content.add(section("Overall", table("", Map.of("all subjects", summary.overall))));
            content.add(section("By subject", table("subject", summary.bySubject)));
            content.add(section("By month (dated answers only)", table("month", summary.byMonth)));
            StringBuilder notes = new StringBuilder();
            if (extraNote != null) {
                notes.append(extraNote).append('\n');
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
                content.add(text(notes.toString().strip()));
            }
        }
        content.revalidate();
        content.repaint();
    }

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

    private static JComponent section(String title, JTable table) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        JBLabel heading = new JBLabel(title);
        heading.setFont(heading.getFont().deriveFont(java.awt.Font.BOLD));
        heading.setBorder(BorderFactory.createEmptyBorder(10, 0, 4, 0));
        panel.add(heading, BorderLayout.NORTH);
        JPanel body = new JPanel(new BorderLayout());
        body.add(table.getTableHeader(), BorderLayout.NORTH);
        body.add(table, BorderLayout.CENTER);
        panel.add(body, BorderLayout.CENTER);
        panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, panel.getPreferredSize().height));
        return panel;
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
