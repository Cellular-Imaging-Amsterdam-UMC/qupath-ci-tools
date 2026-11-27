package qupath.ext.citools;

import javafx.beans.InvalidationListener;
import javafx.beans.binding.Bindings;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.Spinner;
import javafx.scene.control.Tooltip;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import org.slf4j.LoggerFactory;
import qupath.lib.gui.QuPathGUI;
import qupath.lib.gui.viewer.OverlayOptions;
import qupath.lib.gui.viewer.QuPathViewer;
import qupath.lib.gui.viewer.QuPathViewerListener;
import qupath.lib.images.ImageData;
import qupath.lib.objects.PathObject;

import java.awt.Shape;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/** Adds the right image to the active QuPath viewer using QuPath's shared tiled image store. */
final class WipeOverlay {
    private static final org.slf4j.Logger logger = LoggerFactory.getLogger(WipeOverlay.class);

    private final QuPathGUI qupath;
    private Session active;

    WipeOverlay(QuPathGUI qupath) {
        this.qupath = qupath;
        qupath.projectProperty().addListener((obs, before, after) -> stop());
    }

    void show(QuPathViewer left, String leftName, String rightName, ImageData<BufferedImage> data) throws IOException {
        stop();
        var session = new Session(left);
        try {
            session.attach(leftName, rightName, data);
            active = session;
        } catch (IOException | RuntimeException | LinkageError e) {
            session.detach();
            throw e;
        }
    }

    private void stop() {
        if (active == null)
            return;
        var session = active;
        active = null;
        var data = session.right.getImageData();
        session.detach();
        closeImage(data);
    }

    static void closeImage(ImageData<BufferedImage> data) {
        if (data == null)
            return;
        try {
            data.getServer().close();
        } catch (Exception e) {
            logger.debug("Could not close comparison image", e);
        }
    }

    private final class Session implements QuPathViewerListener {
        private final QuPathViewer left;
        private final QuPathViewer right;
        private final Pane base;
        private final StackPane pane = new StackPane();
        private final Slider slider = new Slider(0, 1, 0.5);
        private final List<Runnable> removePlaneListeners = new ArrayList<>();
        private final InvalidationListener resize = obs -> resizeOverlay();
        private final ChangeListener<Number> camera = (obs, before, after) -> syncCamera();
        private final ChangeListener<Number> display = (obs, before, after) -> syncDisplay();

        Session(QuPathViewer left) {
            this.left = left;
            base = left.getView();
            var options = new OverlayOptions();
            options.showAnnotationsProperty().set(false);
            options.showDetectionsProperty().set(false);
            options.showTMAGridProperty().set(false);
            options.showPixelClassificationProperty().set(false);
            options.showGridProperty().set(false);
            right = new QuPathViewer(qupath.getImageRegionStore(), options);
        }

        void attach(String leftName, String rightName, ImageData<BufferedImage> data) throws IOException {
            var rightView = right.getView();
            rightView.setMouseTransparent(true);
            rightView.setMinSize(0, 0);
            right.setImageData(data);

            pane.setId("ci-tools-overlay");
            pane.getStyleClass().add("ci-tools-wipe");
            pane.getStylesheets().add(WipeOverlay.class.getResource("workspace.css").toExternalForm());
            pane.setManaged(false);
            pane.setPickOnBounds(false);

            var split = pane.widthProperty().multiply(slider.valueProperty());
            var clip = new Rectangle();
            clip.xProperty().bind(split);
            clip.widthProperty().bind(pane.widthProperty().subtract(split));
            clip.heightProperty().bind(pane.heightProperty());
            rightView.setClip(clip);

            var line = new Rectangle(2, 0, Color.WHITE);
            line.heightProperty().bind(pane.heightProperty());
            line.translateXProperty().bind(split.subtract(pane.widthProperty().divide(2)));
            line.setMouseTransparent(true);
            var grip = new Label("↔");
            grip.setId("ci-tools-divider");
            grip.getStyleClass().add("compare-grip");
            grip.setMaxSize(StackPane.USE_PREF_SIZE, StackPane.USE_PREF_SIZE);
            grip.setCursor(Cursor.H_RESIZE);
            grip.setAccessibleText("Drag the divider to reveal the left or right image");
            // Keep the handle reachable at the ends of the slider.
            grip.translateXProperty().bind(Bindings.createDoubleBinding(() -> {
                double halfGrip = grip.getWidth() / 2;
                double x = Math.clamp(split.get(), halfGrip, Math.max(halfGrip, pane.getWidth() - halfGrip));
                return x - pane.getWidth() / 2;
            }, split, pane.widthProperty(), grip.widthProperty()));
            grip.setOnMousePressed(MouseEvent::consume);
            grip.setOnMouseDragged(event -> {
                if (event.isPrimaryButtonDown() && pane.getWidth() > 0)
                    slider.setValue(Math.clamp(pane.sceneToLocal(event.getSceneX(), event.getSceneY()).getX()
                            / pane.getWidth(), 0, 1));
                event.consume();
            });
            grip.setOnMouseReleased(MouseEvent::consume);
            grip.setOnMouseClicked(MouseEvent::consume);

            slider.setId("ci-tools-slider");
            slider.setAccessibleText("Comparison slider");
            slider.setMinWidth(45);
            HBox.setHgrow(slider, Priority.ALWAYS);
            var fit = new Button("Fit");
            fit.setOnAction(event -> fit());
            var close = new Button("Close");
            close.setId("ci-tools-stop-compare");
            close.setOnAction(event -> {
                stop();
                base.requestFocus();
            });

            var names = new GridPane();
            names.setHgap(16);
            var leftColumn = new ColumnConstraints();
            leftColumn.setPercentWidth(50);
            var rightColumn = new ColumnConstraints();
            rightColumn.setPercentWidth(50);
            names.getColumnConstraints().setAll(leftColumn, rightColumn);
            names.add(label("Left", leftName, Pos.TOP_LEFT), 0, 0);
            names.add(label("Right", rightName, Pos.TOP_RIGHT), 1, 0);

            var actions = new HBox(8, slider, fit, close);
            actions.setAlignment(Pos.CENTER);
            var toolbar = new VBox(5, names, actions);
            toolbar.setMaxSize(900, StackPane.USE_PREF_SIZE);
            toolbar.getStyleClass().add("compare-toolbar");
            var controls = new StackPane(toolbar);
            controls.setPickOnBounds(false);
            controls.setMaxHeight(StackPane.USE_PREF_SIZE);
            StackPane.setAlignment(controls, Pos.TOP_CENTER);
            StackPane.setMargin(controls, new Insets(10, 12, 0, 12));

            var a = left.getServer();
            var b = right.getServer();
            attachPlane(actions, "Z slice", a.nZSlices(), b.nZSlices(),
                    left.zPositionProperty(), left::setZPosition, right::setZPosition);
            attachPlane(actions, "Time", a.nTimepoints(), b.nTimepoints(),
                    left.tPositionProperty(), left::setTPosition, right::setTPosition);

            pane.getChildren().addAll(rightView, line, grip, controls);
            base.getChildren().add(pane);
            base.widthProperty().addListener(resize);
            base.heightProperty().addListener(resize);
            left.addViewerListener(this);
            left.rotationProperty().addListener(camera);
            left.getImageDisplay().eventCountProperty().addListener(display);
            syncDisplay();
            resizeOverlay();
            syncCamera();
        }

        private void resizeOverlay() {
            pane.resizeRelocate(0, 0, base.getWidth(), base.getHeight());
        }

        private Label label(String side, String name, Pos alignment) {
            var label = new Label(name);
            label.setId("ci-tools-" + side.toLowerCase(java.util.Locale.ROOT) + "-name");
            label.setAccessibleText(side + " image: " + name);
            label.setWrapText(true);
            label.setAlignment(alignment);
            label.setMaxWidth(Double.MAX_VALUE);
            label.setMinWidth(0);
            label.setMinHeight(StackPane.USE_PREF_SIZE);
            label.setTooltip(new Tooltip(name));
            return label;
        }

        private void syncDisplay() {
            var source = left.getImageDisplay();
            var target = right.getImageDisplay();
            if (target.updateFromDisplay(source))
                return;
            // Layouts can differ when an export excludes channels.
            for (var channel : target.availableChannels()) {
                for (var other : source.availableChannels()) {
                    if (channel.getClass() == other.getClass() && channel.getName().equals(other.getName())) {
                        if (channel.getMinDisplay() != other.getMinDisplay() || channel.getMaxDisplay() != other.getMaxDisplay())
                            target.setMinMaxDisplay(channel, other.getMinDisplay(), other.getMaxDisplay());
                        break;
                    }
                }
            }
        }

        private void attachPlane(HBox toolbar, String name, int leftCount, int rightCount,
                                 ObservableValue<Number> leftPosition, IntConsumer setLeft, IntConsumer setRight) {
            int count = Math.max(leftCount, rightCount);
            if (count <= 1)
                return;
            int initial = leftPosition.getValue().intValue();
            setRight.accept(Math.min(initial, rightCount - 1));
            var spinner = new Spinner<Integer>(1, count, initial + 1);
            spinner.setPrefWidth(65);
            spinner.setAccessibleText(name);
            spinner.setTooltip(new Tooltip(name));
            spinner.valueProperty().addListener((obs, before, after) -> {
                int index = after - 1;
                setRight.accept(Math.min(index, rightCount - 1));
                setLeft.accept(Math.min(index, leftCount - 1));
            });
            ChangeListener<Number> changed = (obs, before, after) -> {
                if (after.intValue() != Math.min(spinner.getValue() - 1, leftCount - 1))
                    spinner.getValueFactory().setValue(after.intValue() + 1);
            };
            leftPosition.addListener(changed);
            removePlaneListeners.add(() -> leftPosition.removeListener(changed));
            toolbar.getChildren().add(toolbar.getChildren().size() - 2, spinner);
        }

        private void fit() {
            var a = left.getServer();
            var b = right.getServer();
            int width = Math.max(a.getWidth(), b.getWidth());
            int height = Math.max(a.getHeight(), b.getHeight());
            left.setDownsampleFactor(Math.max(width / Math.max(1, pane.getWidth()),
                    height / Math.max(1, pane.getHeight())), -1, -1);
            left.setCenterPixelLocation(width / 2.0, height / 2.0);
        }

        private void syncCamera() {
            right.setRotation(left.getRotation());
            right.setDownsampleFactor(left.getDownsampleFactor(), -1, -1);
            right.setCenterPixelLocation(left.getCenterPixelX(), left.getCenterPixelY());
        }

        @Override
        public void imageDataChanged(QuPathViewer viewer, ImageData<BufferedImage> before,
                                     ImageData<BufferedImage> after) {
            stop();
        }

        @Override
        public void viewerClosed(QuPathViewer viewer) {
            stop();
        }

        @Override
        public void visibleRegionChanged(QuPathViewer viewer, Shape region) {
            syncCamera();
        }

        @Override
        public void selectedObjectChanged(QuPathViewer viewer, PathObject object) {
        }

        void detach() {
            left.rotationProperty().removeListener(camera);
            left.getImageDisplay().eventCountProperty().removeListener(display);
            left.removeViewerListener(this);
            removePlaneListeners.forEach(Runnable::run);
            base.widthProperty().removeListener(resize);
            base.heightProperty().removeListener(resize);
            base.getChildren().remove(pane);
            right.resetImageData();
            right.closeViewer();
        }
    }
}
