package qupath.ext.citools;

import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.slf4j.LoggerFactory;
import qupath.lib.gui.QuPathGUI;
import qupath.lib.gui.viewer.QuPathViewer;
import qupath.lib.images.ImageData;
import qupath.lib.projects.Project;
import qupath.lib.projects.ProjectImageEntry;

import java.awt.image.BufferedImage;
import java.util.List;

final class CompareTab extends VBox {
    private static final org.slf4j.Logger logger = LoggerFactory.getLogger(CompareTab.class);

    private final QuPathGUI qupath;
    private final WipeOverlay comparison;
    private final Runnable onOpen;
    private final ComboBox<ProjectImageEntry<BufferedImage>> left = imageBox("Left image");
    private final ComboBox<ProjectImageEntry<BufferedImage>> right = imageBox("Right image");
    private final Label status = new Label();
    private long requestId;
    private boolean disposed;

    CompareTab(QuPathGUI qupath, WipeOverlay comparison, Runnable onOpen) {
        super(9);
        this.qupath = qupath;
        this.comparison = comparison;
        this.onOpen = onOpen;
        getStyleClass().add("compare-body");
        var compare = new Button("Compare");
        compare.setId("ci-tools-run-compare");
        compare.getStyleClass().add("ci-tools-primary");
        compare.disableProperty().bind(left.valueProperty().isNull().or(right.valueProperty().isNull())
                .or(Bindings.equal(left.valueProperty(), right.valueProperty())));
        compare.setOnAction(event -> load());

        var choices = new GridPane(10, 5);
        choices.getStyleClass().add("compare-card");
        choices.addRow(0, new Label("Left image"), left, compare);
        choices.addRow(1, new Label("Right image"), right);
        GridPane.setHgrow(left, Priority.ALWAYS);
        GridPane.setHgrow(right, Priority.ALWAYS);

        status.setWrapText(true);
        getChildren().addAll(choices, status);
        left.valueProperty().addListener((obs, before, after) -> cancelLoad());
        right.valueProperty().addListener((obs, before, after) -> cancelLoad());
    }

    void select(Project<BufferedImage> project, List<ProjectImageEntry<BufferedImage>> selected) {
        left.getItems().setAll(project == null ? List.of() : project.getImageList());
        right.getItems().setAll(left.getItems());
        if (selected.size() == 2) {
            left.setValue(selected.get(0));
            right.setValue(selected.get(1));
            load();
        } else {
            left.setValue(null);
            right.setValue(null);
            cancelLoad();
        }
    }

    private void cancelLoad() {
        requestId++;
        status.setText(qupath.getProject() == null ? "Open a QuPath project to compare images."
                : "Choose two images to compare in the QuPath viewer.");
    }

    private void load() {
        var a = left.getValue();
        var b = right.getValue();
        var project = qupath.getProject();
        var viewer = qupath.getViewer();
        if (a == null || b == null || a.equals(b) || project == null || viewer == null)
            return;
        var initialImage = viewer.getImageData();
        long id = ++requestId;
        status.setText("Loading comparison…");
        Thread.ofVirtual().name("ci-tools-image-loading").start(() -> {
            ImageData<BufferedImage> data = null;
            try {
                data = b.readImageData();
                var server = data.getServer();
                qupath.getImageRegionStore().getThumbnail(server, server.nZSlices() / 2, 0, true);
                var loaded = data;
                Platform.runLater(() -> present(id, project, viewer, initialImage, a, b, loaded));
            } catch (Exception | LinkageError e) {
                WipeOverlay.closeImage(data);
                Platform.runLater(() -> error(id, e));
            }
        });
    }

    private void present(long id, Project<BufferedImage> project, QuPathViewer viewer,
                         ImageData<BufferedImage> initialImage, ProjectImageEntry<BufferedImage> a,
                         ProjectImageEntry<BufferedImage> b, ImageData<BufferedImage> data) {
        boolean opened = false;
        try {
            if (disposed || id != requestId)
                return;
            if (qupath.getProject() != project || qupath.getViewer() != viewer || viewer.getImageData() != initialImage) {
                status.setText("The active viewer changed. Click Compare to try again.");
                return;
            }
            if ((initialImage == null || project.getEntry(initialImage) != a) && !qupath.openImageEntry(a)) {
                status.setText("The left image could not be opened. Click Compare to try again.");
                return;
            }
            var target = qupath.getViewer();
            if (disposed || id != requestId || qupath.getProject() != project || target == null
                    || target.getImageData() == null || project.getEntry(target.getImageData()) != a)
                return;
            comparison.show(target, a.getImageName(), b.getImageName(), data);
            opened = true;
            onOpen.run();
        } catch (Exception | LinkageError e) {
            error(id, e);
        } finally {
            if (!opened)
                WipeOverlay.closeImage(data);
        }
    }

    private void error(long id, Throwable error) {
        if (id == requestId && !disposed) {
            logger.warn("Could not load the comparison images", error);
            status.setText("Could not open the comparison images. "
                    + (error.getMessage() == null ? "" : error.getMessage()));
        }
    }

    private static ComboBox<ProjectImageEntry<BufferedImage>> imageBox(String text) {
        var box = new ComboBox<ProjectImageEntry<BufferedImage>>();
        box.setPromptText(text);
        box.setAccessibleText(text);
        box.setMaxWidth(Double.MAX_VALUE);
        box.setPrefWidth(390);
        box.setCellFactory(list -> imageCell());
        box.setButtonCell(imageCell());
        return box;
    }

    private static ListCell<ProjectImageEntry<BufferedImage>> imageCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(ProjectImageEntry<BufferedImage> item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.getImageName());
            }
        };
    }

    void dispose() {
        disposed = true;
    }
}
