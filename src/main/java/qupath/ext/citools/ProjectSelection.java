package qupath.ext.citools;

import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.TreeView;
import javafx.scene.control.TitledPane;
import org.controlsfx.control.MasterDetailPane;
import org.slf4j.LoggerFactory;
import qupath.lib.gui.QuPathGUI;
import qupath.lib.projects.ProjectImageEntry;

import java.awt.image.BufferedImage;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Objects;

/** Integrates with the QuPath 0.7 project tree, which exposes its rows through JavaFX. */
final class ProjectSelection {
    private static final String IMAGE_ROW = "qupath.lib.gui.panes.ProjectTreeRow$ImageRow";
    private static final Method GET_ENTRY = entryAccessor();

    private ProjectSelection() {}

    static TreeView<?> tree(QuPathGUI qupath) {
        var tabs = qupath.getAnalysisTabPane();
        if (tabs == null)
            return null;
        for (var tab : tabs.getTabs()) {
            var tree = findTree(tab.getContent(), false);
            if (tree != null)
                return tree;
        }
        return null;
    }

    static List<ProjectImageEntry<BufferedImage>> images(TreeView<?> tree, QuPathGUI qupath) {
        var project = qupath.getProject();
        if (tree == null || project == null)
            return List.of();
        var rows = tree.getSelectionModel().getSelectedItems();
        if (rows.size() < 2 || rows.size() > 4)
            return List.of();
        var entries = rows.stream()
                .map(item -> entry(item.getValue()))
                .filter(Objects::nonNull).distinct().filter(project.getImageList()::contains).toList();
        return entries.size() == rows.size() ? entries : List.of();
    }

    private static TreeView<?> findTree(Node node, boolean projectBrowser) {
        if (node == null)
            return null;
        boolean insideProject = projectBrowser || node.getStyleClass().contains("project-browser");
        if (insideProject && node instanceof TreeView<?> tree)
            return tree;
        if (node instanceof TitledPane titled)
            return findTree(titled.getContent(), insideProject);
        if (node instanceof MasterDetailPane master)
            return findTree(master.getMasterNode(), insideProject);
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                var tree = findTree(child, insideProject);
                if (tree != null)
                    return tree;
            }
        }
        return null;
    }

    private static Method entryAccessor() {
        try {
            var method = Class.forName(IMAGE_ROW).getDeclaredMethod("getEntry");
            return method.trySetAccessible() ? method : null;
        } catch (ReflectiveOperationException | SecurityException e) {
            LoggerFactory.getLogger(ProjectSelection.class).debug("Project tree selection integration is unavailable", e);
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static ProjectImageEntry<BufferedImage> entry(Object row) {
        if (GET_ENTRY == null || row == null || !GET_ENTRY.getDeclaringClass().isInstance(row))
            return null;
        try {
            return (ProjectImageEntry<BufferedImage>)GET_ENTRY.invoke(row);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }
}
