package study.progresspanel;

import org.junit.jupiter.api.Test;

import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reproduces the "plugin didn't unload fully" leak without the IDE: something outside the plugin (the JDK's macOS
 * accessibility bridge) keeps holding a platform tab pane. If the pane still holds a table whose model is a class of the
 * plugin, the plugin's class loader can never be released.
 */
class UiCleanupTest {
    /** Stands for a class of the plugin, for example the anonymous table model in ProgressPanel. */
    public static class PluginModel extends DefaultTableModel {}

    /** A class loader of its own for PluginModel, like the plugin class loader of an installed plugin. */
    private static final class PluginLoader extends ClassLoader {
        PluginLoader(ClassLoader parent) {
            super(parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.equals(PluginModel.class.getName())) {
                return super.loadClass(name, resolve);
            }
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null) {
                    try (InputStream in = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                        byte[] bytes = in.readAllBytes();
                        loaded = defineClass(name, bytes, 0, bytes.length);
                    } catch (IOException e) {
                        throw new ClassNotFoundException(name, e);
                    }
                }
                return loaded;
            }
        }
    }

    private static boolean collected(WeakReference<?> reference) throws InterruptedException {
        for (int i = 0; i < 30 && reference.get() != null; i++) {
            System.gc();
            Thread.sleep(50);
        }
        return reference.get() == null;
    }

    /** Builds a tab pane whose page holds a table with a model of the "plugin"; returns the pane and a weak ref to the loader. */
    private static Object[] build() throws Exception {
        PluginLoader loader = new PluginLoader(UiCleanupTest.class.getClassLoader());
        DefaultTableModel model = (DefaultTableModel) loader.loadClass(PluginModel.class.getName())
                .getDeclaredConstructor().newInstance();
        model.setColumnIdentifiers(new Object[]{"a", "b"});
        JTabbedPane pane = new JTabbedPane();
        pane.addTab("Path", new JScrollPane(new JTable(model)));
        return new Object[]{pane, new WeakReference<>(loader)};
    }

    @Test
    void aHeldTabPaneKeepsThePluginAliveUntilItIsStripped() throws Exception {
        Object[] built = build();
        JTabbedPane held = (JTabbedPane) built[0]; // what the accessibility bridge keeps
        @SuppressWarnings("unchecked")
        WeakReference<ClassLoader> loader = (WeakReference<ClassLoader>) built[1];
        built = null;

        assertFalse(collected(loader), "the baseline must leak, or this test proves nothing");

        UiCleanup.strip(held);
        assertTrue(collected(loader), "after strip() the held pane must no longer reach the plugin");
        assertTrue(held.getTabCount() == 0, "the pane itself is only emptied");
    }
}
