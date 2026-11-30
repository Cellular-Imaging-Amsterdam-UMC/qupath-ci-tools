package qupath.ext.citools;

import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.Observable;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.Slider;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.slf4j.LoggerFactory;
import qupath.lib.gui.QuPathGUI;
import qupath.lib.gui.viewer.QuPathViewer;
import qupath.lib.images.ImageData;
import qupath.lib.projects.Project;
import qupath.lib.projects.ProjectImageEntry;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

final class CompareTab extends VBox {
    private static final org.slf4j.Logger logger = LoggerFactory.getLogger(CompareTab.class);

    private final QuPathGUI qupath;
    private final WipeOverlay comparison;
    private final Consumer<Boolean> onOpen;
    private final Runnable onLayoutChanged;
    private final ComboBox<Integer> imageCount = new ComboBox<>(FXCollections.observableArrayList(2, 3, 4));
    private final List<ComboBox<ProjectImageEntry<BufferedImage>>> imageBoxes =
            List.of(imageBox(1), imageBox(2), imageBox(3), imageBox(4));
    private final List<Label> imageLabels = List.of(new Label(), new Label(), new Label(), new Label());
    private final Slider leftRight = dialogSlider("Left / right", "ci-tools-dialog-slider");
    private final Slider upDown = dialogSlider("Up / down", "ci-tools-dialog-slider-y");
    private final VBox dividerControls = new VBox(5,
            sliderRow("Left / right", leftRight), sliderRow("Up / down", upDown));
    private final Label status = new Label();
    private WipeOverlay.Dividers dividers;
    private long requestId;
    private boolean disposed;

    CompareTab(QuPathGUI qupath, WipeOverlay comparison, Consumer<Boolean> onOpen, Runnable onLayoutChanged) {
        super(9);
        this.qupath = qupath;
        this.comparison = comparison;
        this.onOpen = onOpen;
        this.onLayoutChanged = onLayoutChanged;
        getStyleClass().add("compare-body");

        imageCount.setId("ci-tools-image-count");
        imageCount.setAccessibleText("Number of images");
        imageCount.setValue(2);
        var compare = CiUi.button("Compare");
        compare.setId("ci-tools-run-compare");
        compare.getStyleClass().add("ci-tools-primary");
        var inputs = new ArrayList<Observable>();
        inputs.add(imageCount.valueProperty());
        imageBoxes.forEach(box -> inputs.add(box.valueProperty()));
        compare.disableProperty().bind(Bindings.createBooleanBinding(
                () -> chosenImages().size() != imageCount.getValue(), inputs.toArray(Observable[]::new)));
        compare.setMinWidth(Region.USE_PREF_SIZE);
        compare.setOnAction(event -> load(false));

        var choices = new GridPane(10, 5);
        choices.getStyleClass().add("compare-card");
        var countLabel = new Label("Images");
        countLabel.setLabelFor(imageCount);
        var pick = CiUi.button("Choose images…");
        pick.setOnAction(event -> {
            var project = qupath.getProject();
            if (project == null) return;
            CiUi.chooseImages(qupath, getScene().getWindow(), project.getImageList(), chosenImages(),
                    "Compare images", "Move two to four images to the right-hand list.").ifPresent(chosen -> {
                if (chosen.size() < 2 || chosen.size() > 4) {
                    status.setText("Choose two to four distinct images.");
                    return;
                }
                showSelection(project, chosen);
            });
        });
        choices.addRow(0, countLabel, new HBox(8, imageCount, pick));
        for (int i = 0; i < imageBoxes.size(); i++) {
            var box = imageBoxes.get(i);
            var label = imageLabels.get(i);
            label.setLabelFor(box);
            label.setMinWidth(Region.USE_PREF_SIZE);
            choices.addRow(i + 1, label, box);
            GridPane.setHgrow(box, Priority.ALWAYS);
            label.managedProperty().bind(label.visibleProperty());
            box.managedProperty().bind(box.visibleProperty());
            box.valueProperty().addListener((obs, before, after) -> cancelLoad());
        }

        dividerControls.getStyleClass().add("compare-card");
        dividerControls.managedProperty().bind(dividerControls.visibleProperty());
        dividerControls.setVisible(false);
        status.setWrapText(true);
        status.managedProperty().bind(status.visibleProperty());
        status.visibleProperty().bind(status.textProperty().isNotEmpty());
        status.textProperty().addListener((obs, before, after) -> onLayoutChanged.run());
        var footer = new HBox(compare);
        footer.setAlignment(Pos.CENTER_RIGHT);
        getChildren().addAll(choices, dividerControls, status, footer);
        updateImageRoles();
        imageCount.valueProperty().addListener((obs, before, after) -> {
            updateImageRoles();
            cancelLoad();
            onLayoutChanged.run();
        });
    }

    void select(Project<BufferedImage> project, List<ProjectImageEntry<BufferedImage>> selected) {
        showSelection(project, selected);
        if (!selected.isEmpty()) load(true);
    }

    private void showSelection(Project<BufferedImage> project, List<ProjectImageEntry<BufferedImage>> selected) {
        var images = project == null ? List.<ProjectImageEntry<BufferedImage>>of() : project.getImageList();
        imageCount.setValue(selected.isEmpty() ? 2 : selected.size());
        for (int i = 0; i < imageBoxes.size(); i++) {
            var box = imageBoxes.get(i);
            box.getItems().setAll(images);
            box.setValue(i < selected.size() ? selected.get(i) : null);
        }
        cancelLoad();

    }

    private void updateImageRoles() {
        var roles = WipeOverlay.imageRoles(imageCount.getValue());
        for (int i = 0; i < imageBoxes.size(); i++) {
            var box = imageBoxes.get(i);
            var label = imageLabels.get(i);
            boolean visible = i < roles.size();
            box.setVisible(visible);
            label.setVisible(visible);
            if (visible) {
                String text = roles.get(i) + " image";
                box.setPromptText(text);
                box.setAccessibleText(text);
                label.setText(text);
            }
        }
    }

    private List<ProjectImageEntry<BufferedImage>> chosenImages() {
        return imageBoxes.subList(0, imageCount.getValue()).stream()
                .map(ComboBox::getValue)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
    }

    private void cancelLoad() {
        requestId++;
        status.setText(qupath.getProject() == null ? "Open a QuPath project to compare images."
                : "Choose " + imageCount.getValue() + " different images to compare in the QuPath viewer.");
    }

    private void load(boolean autoClose) {
        var entries = chosenImages();
        var project = qupath.getProject();
        var viewer = qupath.getViewer();
        if (entries.size() != imageCount.getValue() || project == null || viewer == null)
            return;
        var initialImage = viewer.getImageData();
        long id = ++requestId;
        status.setText("Loading comparison…");
        Thread.ofVirtual().name("ci-tools-image-loading").start(() -> {
            var images = new ArrayList<ImageData<BufferedImage>>();
            try {
                for (var entry : entries.subList(1, entries.size())) {
                    var data = entry.readImageData();
                    images.add(data);
                    var server = data.getServer();
                    qupath.getImageRegionStore().getThumbnail(server, server.nZSlices() / 2, 0, true);
                }
                Platform.runLater(() -> present(id, project, viewer, initialImage, entries, images, autoClose));
            } catch (Exception | LinkageError e) {
                images.forEach(WipeOverlay::closeImage);
                Platform.runLater(() -> error(id, e));
            }
        });
    }

    private void present(long id, Project<BufferedImage> project, QuPathViewer viewer,
                         ImageData<BufferedImage> initialImage, List<ProjectImageEntry<BufferedImage>> entries,
                         List<ImageData<BufferedImage>> images, boolean autoClose) {
        boolean opened = false;
        try {
            if (disposed || id != requestId)
                return;
            if (qupath.getProject() != project || qupath.getViewer() != viewer || viewer.getImageData() != initialImage) {
                status.setText("The active viewer changed. Click Compare to try again.");
                return;
            }
            var first = entries.getFirst();
            if ((initialImage == null || project.getEntry(initialImage) != first) && !qupath.openImageEntry(first)) {
                status.setText("The first image could not be opened. Click Compare to try again.");
                return;
            }
            var target = qupath.getViewer();
            if (disposed || id != requestId || qupath.getProject() != project || target == null
                    || target.getImageData() == null || project.getEntry(target.getImageData()) != first)
                return;
            boolean keepDialog = entries.size() > 2 && !autoClose;
            var controls = comparison.show(target, entries.stream().map(ProjectImageEntry::getImageName).toList(),
                    images, () -> showDividers(null));
            opened = true;
            status.setText("");
            if (keepDialog)
                showDividers(controls);
            onOpen.accept(keepDialog);
        } catch (Exception | LinkageError e) {
            error(id, e);
        } finally {
            if (!opened)
                images.forEach(WipeOverlay::closeImage);
        }
    }

    private void showDividers(WipeOverlay.Dividers controls) {
        if (dividers != null) {
            leftRight.valueProperty().unbindBidirectional(dividers.leftRight());
            upDown.valueProperty().unbindBidirectional(dividers.upDown());
        }
        dividers = controls;
        if (controls != null) {
            leftRight.valueProperty().bindBidirectional(controls.leftRight());
            upDown.valueProperty().bindBidirectional(controls.upDown());
        }
        dividerControls.setVisible(controls != null);
        if (!disposed)
            onLayoutChanged.run();
    }

    private void error(long id, Throwable error) {
        if (id == requestId && !disposed) {
            logger.warn("Could not load the comparison images", error);
            status.setText("Could not open the comparison images. "
                    + (error.getMessage() == null ? "" : error.getMessage()));
        }
    }

    private static ComboBox<ProjectImageEntry<BufferedImage>> imageBox(int position) {
        var box = new ComboBox<ProjectImageEntry<BufferedImage>>();
        box.setId("ci-tools-image-" + position);
        box.setMinWidth(0);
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

    private static Slider dialogSlider(String label, String id) {
        var slider = new Slider(0, 1, 0.5);
        slider.setId(id);
        slider.setAccessibleText(label + " divider");
        HBox.setHgrow(slider, Priority.ALWAYS);
        return slider;
    }

    private static HBox sliderRow(String text, Slider slider) {
        var label = new Label(text);
        label.setLabelFor(slider);
        label.setMinWidth(75);
        var row = new HBox(8, label, slider);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    void dispose() {
        disposed = true;
        showDividers(null);
    }
}