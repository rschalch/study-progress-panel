package study.progresspanel;

import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;
import java.awt.Component;
import java.awt.Container;

/**
 * Takes a Swing tree apart so nothing of this plugin stays reachable from it.
 *
 * Why: the JDK's macOS accessibility bridge (sun.lwawt.macosx.CAccessible) keeps a static timer that can hold on to the
 * last component it was told about, for example a tab pane the mouse was over. Removing that pane from its parent does
 * not help, because the pane still holds its pages, the pages hold tables, and the tables hold table models and cell
 * renderers that are classes of this plugin. That keeps the plugin class loader alive, and the IDE then warns that the
 * plugin "didn't unload fully" after an update. After strip() the held component is an empty platform object.
 */
final class UiCleanup {
    private UiCleanup() {}

    /** Removes every child, bottom up, and gives every table a platform model (dropping our models and renderers). */
    static void strip(Component component) {
        if (component == null) {
            return;
        }
        try {
            if (component instanceof JTable table) {
                table.setModel(new DefaultTableModel()); // columns are rebuilt, so renderers set on them are dropped
            }
            if (component instanceof Container container) {
                for (Component child : container.getComponents()) {
                    strip(child);
                }
                container.removeAll();
            }
        } catch (RuntimeException e) {
            // cleanup must never break disposing; whatever could not be stripped stays as it was
        }
    }
}
