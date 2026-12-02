package study.progresspanel;

import com.intellij.ide.BrowserUtil;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.util.ui.HTMLEditorKitBuilder;
import com.intellij.util.ui.JBUI;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.JEditorPane;
import java.awt.Dimension;
import java.awt.event.ActionEvent;

/** The Help window: how to use the panel and how to prepare data for it. */
final class HelpDialog extends DialogWrapper {
    HelpDialog(@Nullable Project project) {
        super(project, false);
        setTitle("Study Progress: Help");
        init();
    }

    @Override
    protected @NotNull JComponent createCenterPanel() {
        JEditorPane pane = new JEditorPane();
        pane.setEditorKit(new HTMLEditorKitBuilder().withWordWrapViewFactory().build());
        pane.setEditable(false);
        pane.setText(HelpText.html());
        pane.setCaretPosition(0);
        pane.setBorder(JBUI.Borders.empty(8));
        JBScrollPane scroll = new JBScrollPane(pane);
        scroll.setPreferredSize(new Dimension(JBUI.scale(680), JBUI.scale(560)));
        return scroll;
    }

    @Override
    protected Action @NotNull [] createActions() {
        return new Action[]{getOKAction()};
    }

    @Override
    protected Action @NotNull [] createLeftSideActions() {
        return new Action[]{new AbstractAction("Open full guide") {
            @Override
            public void actionPerformed(ActionEvent e) {
                BrowserUtil.browse(HelpText.GUIDE_URL);
            }
        }};
    }
}
