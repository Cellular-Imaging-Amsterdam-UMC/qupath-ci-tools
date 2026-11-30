package qupath.ext.citools;

import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TreeView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;
import qupath.lib.common.Version;
import qupath.lib.gui.QuPathGUI;
import qupath.lib.gui.extensions.QuPathExtension;
import qupath.lib.projects.Project;
import qupath.lib.projects.ProjectImageEntry;

import java.awt.image.BufferedImage;
import java.util.List;

/** A tabbed workspace for microscopy utilities. */
public final class CIToolsExtension implements QuPathExtension {
    private static final String NAME = "CI Tools";
    private static final String ACTION = "Compare images…";
    private boolean installed;
    private TreeView<?> projectTree;
    private Stage stage;
    private WipeOverlay comparison;
    private CompareTab compare;
    private Tab comparePage;
    private TabPane tabs;

    @Override
    public void installExtension(QuPathGUI qupath) {
        if (installed)
            return;
        installed = true;
        comparison = new WipeOverlay(qupath);
        var menu = qupath.getMenu("Extensions>" + NAME, true);
        menu.setGraphic(CIToolsIcon.view(16));
        var compareAction = new MenuItem(ACTION);
        compareAction.setOnAction(event -> {
            installProjectMenu(qupath);
            show(qupath, ProjectSelection.images(projectTree, qupath));
        });
        menu.getItems().add(compareAction);
        Platform.runLater(() -> installProjectMenu(qupath));
    }

    private void installProjectMenu(QuPathGUI qupath) {
        if (projectTree != null)
            return;
        var tree = ProjectSelection.tree(qupath);
        if (tree == null || tree.getContextMenu() == null)
            return;
        projectTree = tree;
        var action = new MenuItem(ACTION, CIToolsIcon.view(16));
        action.disableProperty().bind(Bindings.createBooleanBinding(
                () -> ProjectSelection.images(tree, qupath).isEmpty(),
                tree.getSelectionModel().getSelectedItems(), qupath.projectProperty()));
        action.setOnAction(event -> {
            var selected = ProjectSelection.images(tree, qupath);
            if (!selected.isEmpty())
                show(qupath, selected);
        });
        tree.getContextMenu().getItems().addAll(new SeparatorMenuItem(), action);
    }

    private void show(QuPathGUI qupath, List<ProjectImageEntry<BufferedImage>> selection) {
        if (stage != null) {
            tabs.getSelectionModel().select(comparePage);
            if (!selection.isEmpty())
                compare.select(qupath.getProject(), selection);
            stage.toFront();
            return;
        }
        stage = new Stage();
        stage.setTitle(NAME);
        stage.initOwner(qupath.getStage());
        stage.setMinWidth(580);
        stage.setResizable(false);
        CIToolsIcon.apply(stage);
        var title = new Label(NAME);
        title.getStyleClass().add("ci-tools-title");
        var header = new HBox(10, CIToolsIcon.view(32), title);
        header.getStyleClass().add("ci-tools-header");
        header.setAlignment(Pos.CENTER_LEFT);
        compare = new CompareTab(qupath, comparison, multipleRows -> {
            if (!multipleRows) {
                stage.hide();
                qupath.getStage().toFront();
                qupath.getViewer().getView().requestFocus();
            }
        }, stage::sizeToScene);
        comparePage = new Tab("Compare", compare);
        comparePage.setClosable(false);
        tabs = new TabPane(comparePage);
        var root = new BorderPane(tabs);
        root.setTop(header);
        root.getStyleClass().add("ci-tools");
        root.setPrefWidth(620);
        var scene = new Scene(root);
        scene.getStylesheets().add(CIToolsExtension.class.getResource("workspace.css").toExternalForm());
        stage.setScene(scene);

        ChangeListener<Project<BufferedImage>> changed =
                (obs, previous, current) -> compare.select(current, List.of());
        qupath.projectProperty().addListener(changed);
        stage.setOnHidden(event -> {
            qupath.projectProperty().removeListener(changed);
            compare.dispose();
            stage = null;
            compare = null;
            tabs = null;
            comparePage = null;
        });
        stage.show();
        compare.select(qupath.getProject(), selection);
    }

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public String getDescription() {
        return "Compare two to four QuPath project images with synchronized dividers.";
    }

    @Override
    public Version getQuPathVersion() {
        return Version.parse("v0.7.0");
    }
}
