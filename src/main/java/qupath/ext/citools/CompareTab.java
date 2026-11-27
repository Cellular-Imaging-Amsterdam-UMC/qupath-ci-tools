package qupath.ext.citools;

import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.Slider;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.slf4j.LoggerFactory;
import qupath.lib.gui.QuPathGUI;
import qupath.lib.images.ImageData;
import qupath.lib.projects.Project;
import qupath.lib.projects.ProjectImageEntry;

import java.awt.image.BufferedImage;
import java.util.List;

final class CompareTab extends VBox {
    private static final org.slf4j.Logger logger = LoggerFactory.getLogger(CompareTab.class);

    private final ComboBox<ProjectImageEntry<BufferedImage>> left = imageBox("Left image");
    private final ComboBox<ProjectImageEntry<BufferedImage>> right = imageBox("Right image");
    private final Label status = new Label();
    private final Label leftName = new Label();
    private final Label rightName = new Label();
    private final WipeViewport viewport;
    private final HBox zControl;
    private final HBox tControl;
    private final Spinner<Integer> z = new Spinner<>(1, 1, 1);
    private final Spinner<Integer> time = new Spinner<>(1, 1, 1);
    private final Button fit = new Button("Fit");
    private final Slider divider = new Slider(0, 1, 0.5);
    private ImageData<BufferedImage> currentA;
    private ImageData<BufferedImage> currentB;
    private long requestId;
    private boolean disposed;

    CompareTab(QuPathGUI qupath) {
        super(9);
        getStyleClass().add("compare-body");
        viewport = new WipeViewport(qupath);
        var compare = new Button("Compare");
        compare.setId("ci-tools-run-compare");
        compare.getStyleClass().add("ci-tools-primary");
        compare.disableProperty().bind(left.valueProperty().isNull().or(right.valueProperty().isNull())
                .or(Bindings.equal(left.valueProperty(), right.valueProperty())));
        compare.setOnAction(event -> load());
        fit.setOnAction(event -> viewport.fitImages());
        fit.setDisable(true);

        var choices = new GridPane(10, 5);
        choices.getStyleClass().add("compare-card");
        choices.addRow(0, new Label("Left image"), left, compare);
        choices.addRow(1, new Label("Right image"), right);
        GridPane.setHgrow(left, Priority.ALWAYS);
        GridPane.setHgrow(right, Priority.ALWAYS);

        leftName.getStyleClass().add("compare-left");
        rightName.getStyleClass().add("compare-right");
        leftName.setMaxWidth(Double.MAX_VALUE);
        rightName.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(leftName, Priority.ALWAYS);
        rightName.setAlignment(Pos.CENTER_RIGHT);
        var names = new HBox(12, leftName, rightName);
        VBox.setVgrow(viewport, Priority.ALWAYS);

        divider.setId("ci-tools-slider");
        divider.setAccessibleText("Comparison slider");
        divider.valueProperty().bindBidirectional(viewport.dividerProperty());
        divider.setDisable(true);
        divider.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(divider, Priority.ALWAYS);
        zControl = planeControl("Z slice", z);
        tControl = planeControl("Time", time);
        z.valueProperty().addListener((obs, before, after) -> applyPlane());
        time.valueProperty().addListener((obs, before, after) -> applyPlane());
        var navigation = new HBox(12, fit, zControl, tControl, divider);
        navigation.setAlignment(Pos.CENTER_LEFT);
        navigation.getStyleClass().add("compare-card");
        status.setWrapText(true);
        getChildren().addAll(choices, names, viewport, navigation, status);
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
            reset();
            status.setText(project == null ? "Open a QuPath project to compare images."
                    : "Choose two project images to compare.");
        }
    }

    private void load() {
        var a = left.getValue();
        var b = right.getValue();
        if (a == null || b == null || a.equals(b))
            return;
        long id = ++requestId;
        status.setText("Loading images…");
        Thread.ofVirtual().name("ci-tools-image-loading").start(() -> {
            ImageData<BufferedImage> dataA = null;
            ImageData<BufferedImage> dataB = null;
            try {
                dataA = a.readImageData();
                dataA.getServer().getMetadata();
                dataB = b.readImageData();
                dataB.getServer().getMetadata();
                var loadedA = dataA;
                var loadedB = dataB;
                Platform.runLater(() -> present(id, a.getImageName(), b.getImageName(), loadedA, loadedB));
            } catch (Exception e) {
                close(dataA);
                close(dataB);
                Platform.runLater(() -> error(id, e));
            }
        });
    }

    private void present(long id, String nameA, String nameB, ImageData<BufferedImage> a, ImageData<BufferedImage> b) {
        if (id != requestId || disposed) {
            close(a);
            close(b);
            return;
        }
        var previousA = currentA;
        var previousB = currentB;
        try {
            viewport.images(a, b);
            currentA = a;
            currentB = b;
        } catch (Exception e) {
            reset();
            close(a);
            close(b);
            error(requestId, e);
            return;
        }
        close(previousA);
        close(previousB);
        leftName.setText(nameA);
        rightName.setText(nameB);
        fit.setDisable(false);
        divider.setDisable(false);
        var serverA = a.getServer();
        var serverB = b.getServer();
        setPlaneRange(z, zControl, Math.max(serverA.nZSlices(), serverB.nZSlices()));
        setPlaneRange(time, tControl, Math.max(serverA.nTimepoints(), serverB.nTimepoints()));
        applyPlane();
        boolean differentSize = serverA.getWidth() != serverB.getWidth() || serverA.getHeight() != serverB.getHeight();
        boolean differentPlanes = serverA.nZSlices() != serverB.nZSlices() || serverA.nTimepoints() != serverB.nTimepoints();
        String hint = differentSize ? "Different image sizes. Aligned at the upper-left pixel. " : "";
        if (differentPlanes)
            hint += "Each image stops at its last available slice or time point. ";
        status.setText(hint + "Drag to pan. Scroll to zoom.");
    }

    private void applyPlane() {
        if (z.getValue() != null && time.getValue() != null)
            viewport.plane(z.getValue() - 1, time.getValue() - 1);
    }

    private static void setPlaneRange(Spinner<Integer> spinner, HBox control, int count) {
        spinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(1, count));
        control.setVisible(count > 1);
    }

    private static HBox planeControl(String name, Spinner<Integer> spinner) {
        spinner.setPrefWidth(76);
        spinner.setAccessibleText(name);
        var control = new HBox(6, new Label(name), spinner);
        control.setAlignment(Pos.CENTER_LEFT);
        control.managedProperty().bind(control.visibleProperty());
        control.setVisible(false);
        return control;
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

    private void reset() {
        requestId++;
        try {
            viewport.images(null, null);
        } catch (Exception e) {
            logger.debug("Could not reset comparison viewers", e);
        }
        close(currentA);
        close(currentB);
        currentA = null;
        currentB = null;
        leftName.setText("");
        rightName.setText("");
        divider.setDisable(true);
        fit.setDisable(true);
        zControl.setVisible(false);
        tControl.setVisible(false);
    }

    private void error(long id, Exception e) {
        if (id == requestId && !disposed) {
            logger.warn("Could not load the comparison images", e);
            status.setText("Could not open the comparison images. " + (e.getMessage() == null ? "" : e.getMessage()));
        }
    }

    private static void close(ImageData<BufferedImage> data) {
        if (data == null)
            return;
        try {
            data.getServer().close();
        } catch (Exception e) {
            logger.debug("Could not close comparison image", e);
        }
    }

    void dispose() {
        disposed = true;
        reset();
        viewport.dispose();
    }
}
