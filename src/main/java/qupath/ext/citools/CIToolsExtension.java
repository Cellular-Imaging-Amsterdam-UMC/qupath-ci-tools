package qupath.ext.citools;

import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TreeView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.stage.Screen;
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
    private Tab calibrationPage;
    private TabPane tabs;

    @Override
    public void installExtension(QuPathGUI qupath) {
        if (installed)
            return;
        installed = true;
        comparison = new WipeOverlay(qupath);
        var menu = qupath.getMenu("Extensions>" + NAME, true);
        var menuIcon = new javafx.scene.image.ImageView(new javafx.scene.image.Image(
                CIToolsExtension.class.getResourceAsStream("workflow-step.png")));
        menuIcon.setFitWidth(16);
        menuIcon.setFitHeight(16);
        menuIcon.setPreserveRatio(true);
        menu.setGraphic(menuIcon);
        var compareAction = CiUi.item(ACTION);
        compareAction.setOnAction(event -> {
            installProjectMenu(qupath);
            show(qupath, ProjectSelection.images(projectTree, qupath));
        });
        var calibrate = CiUi.item("Calibration…", CiUi.iconFor("calibration"));
        calibrate.setOnAction(event -> show(qupath, List.of(), true));
        menu.getItems().addAll(compareAction, calibrate);
        Platform.runLater(() -> installProjectMenu(qupath));
        CiGuide.install(qupath, menu);
    }

    private void installProjectMenu(QuPathGUI qupath) {
        if (projectTree != null)
            return;
        var tree = ProjectSelection.tree(qupath);
        if (tree == null || tree.getContextMenu() == null)
            return;
        projectTree = tree;
        var action = CiUi.item(ACTION, CIToolsIcon.view(16));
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
        show(qupath, selection, false);
    }

    private void show(QuPathGUI qupath, List<ProjectImageEntry<BufferedImage>> selection, boolean calibration) {
        if (stage != null) {
            tabs.getSelectionModel().select(calibration ? calibrationPage : comparePage);
            if (!selection.isEmpty())
                compare.select(qupath.getProject(), selection);
            stage.toFront();
            return;
        }
        stage = new Stage();
        stage.setTitle(NAME);
        stage.initOwner(qupath.getStage());
        stage.setMinWidth(580);
        double maxHeight = heightLimit(screenBounds(qupath.getStage()));
        stage.setMaxHeight(maxHeight);
        stage.setHeight(Math.min(440, maxHeight));
        CIToolsIcon.apply(stage);
        var title = new Label(NAME);
        title.getStyleClass().add("ci-tools-title");
        var header = new HBox(10, CIToolsIcon.view(32), title, CiGuide.help());
        header.getStyleClass().add("ci-tools-header");
        header.setAlignment(Pos.CENTER_LEFT);
        var dialogStage = stage;
        var scroll = new ScrollPane();
        scroll.setFitToWidth(true);
        scroll.setMinHeight(0);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.getStyleClass().add("compare-scroll");
        var root = new BorderPane();
        Runnable resize = () -> Platform.runLater(() -> resizeDialog(dialogStage, root, scroll));
        compare = new CompareTab(qupath, comparison, keepDialog -> {
            if (!keepDialog) {
                dialogStage.hide();
                qupath.getStage().toFront();
                qupath.getViewer().getView().requestFocus();
            }
        }, resize);
        scroll.setContent(compare);
        comparePage = new Tab("Compare", scroll);
        comparePage.setClosable(false);
        calibrationPage = new Tab("Calibration", WorkflowCalibration.tab(qupath));
        calibrationPage.setClosable(false);
        tabs = new TabPane(comparePage, calibrationPage);
        tabs.getSelectionModel().select(calibration ? calibrationPage : comparePage);
        tabs.getSelectionModel().selectedItemProperty().addListener((obs, oldPage, newPage) -> {
            if (newPage == calibrationPage) calibrationPage.setContent(WorkflowCalibration.tab(qupath));
        });
        root.setCenter(tabs);
        root.setTop(header);
        root.getStyleClass().add("ci-tools");
        root.setPrefWidth(620);
        var scene = new Scene(root);
        scene.getStylesheets().add(CIToolsExtension.class.getResource("workspace.css").toExternalForm());
        stage.setScene(scene);

        ChangeListener<Project<BufferedImage>> changed =
                (obs, previous, current) -> compare.select(current, List.of());
        qupath.projectProperty().addListener(changed);
        ChangeListener<qupath.lib.images.ImageData<BufferedImage>> imageChanged =
                (obs, before, after) -> calibrationPage.setContent(WorkflowCalibration.tab(qupath));
        qupath.imageDataProperty().addListener(imageChanged);
        stage.setOnHidden(event -> {
            qupath.projectProperty().removeListener(changed);
            qupath.imageDataProperty().removeListener(imageChanged);
            compare.dispose();
            stage = null;
            compare = null;
            tabs = null;
            comparePage = null;
            calibrationPage = null;
        });
        dialogStage.setOnShown(event -> resize.run());
        var moved = (javafx.beans.InvalidationListener) obs -> {
            if (dialogStage.isShowing() && dialogStage.getMaxHeight() != heightLimit(screenBounds(dialogStage)))
                resize.run();
        };
        dialogStage.xProperty().addListener(moved);
        dialogStage.yProperty().addListener(moved);
        dialogStage.show();
        compare.select(qupath.getProject(), selection);
    }

    private static void resizeDialog(Stage dialog, BorderPane root, ScrollPane scroll) {
        if (!dialog.isShowing())
            return;
        root.applyCss();
        root.layout();
        var viewport = scroll.getViewportBounds();
        double contentWidth = viewport.getWidth() > 0 ? viewport.getWidth() : dialog.getScene().getWidth();
        double contentHeight = scroll.getContent().prefHeight(contentWidth);
        // The scene, tabs and window frame consume the height outside the viewport.
        double chromeHeight = Math.max(0, dialog.getHeight() - viewport.getHeight());
        double neededHeight = Math.ceil(contentHeight + chromeHeight + 3);
        var bounds = screenBounds(dialog);
        double maxHeight = heightLimit(bounds);
        double desiredHeight = Math.min(Math.max(dialog.getHeight(), neededHeight), maxHeight);
        dialog.setMaxHeight(maxHeight);
        if (Math.abs(dialog.getHeight() - desiredHeight) > 1)
            dialog.setHeight(desiredHeight);
        if (dialog.getY() + dialog.getHeight() > bounds.getMaxY())
            dialog.setY(bounds.getMaxY() - dialog.getHeight());
    }

    private static Rectangle2D screenBounds(Stage dialog) {
        return Screen.getScreensForRectangle(dialog.getX() + dialog.getWidth() / 2, dialog.getY(), 1, 1)
                .stream().findFirst().orElse(Screen.getPrimary()).getVisualBounds();
    }

    private static double heightLimit(Rectangle2D bounds) {
        return Math.floor(bounds.getHeight() * 0.70);
    }


    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public String getDescription() {
        return "Compare project images and edit spatial and temporal calibration.";
    }

    @Override
    public Version getQuPathVersion() {
        return Version.parse("v0.7.0");
    }
}
