package study.progresspanel;

import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowFactory;
import com.intellij.ui.content.Content;
import com.intellij.ui.content.ContentFactory;
import org.jetbrains.annotations.NotNull;

public final class ProgressToolWindowFactory implements ToolWindowFactory, DumbAware {
    // The icon is set here, not with icon="..." in plugin.xml: see PanelIcon for why (the IDE's icon cache).
    @Override
    public void init(@NotNull ToolWindow toolWindow) {
        toolWindow.setIcon(PanelIcon.create());
    }

    @Override
    public void createToolWindowContent(@NotNull Project project, @NotNull ToolWindow toolWindow) {
        ProgressPanel panel = new ProgressPanel(project);
        Content content = ContentFactory.getInstance().createContent(panel, "", false);
        content.setDisposer(panel);
        toolWindow.getContentManager().addContent(content);
        toolWindow.setTitleActions(panel.titleActions());
        toolWindow.setAdditionalGearActions(panel.gearActions());
    }
}
