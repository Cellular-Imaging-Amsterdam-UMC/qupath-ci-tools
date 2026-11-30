package qupath.ext.citools;

import javafx.beans.InvalidationListener;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.DoubleBinding;
import javafx.beans.property.DoubleProperty;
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
import java.util.Locale;
import java.util.function.ObjIntConsumer;
import java.util.function.ToIntFunction;

/** Shows additional images in the active QuPath viewer using QuPath's shared tiled image store. */
final class WipeOverlay {
    private static final org.slf4j.Logger logger = LoggerFactory.getLogger(WipeOverlay.class);

    record Dividers(DoubleProperty leftRight, DoubleProperty upDown) {}

    private final QuPathGUI qupath;
    private Session active;

    WipeOverlay(QuPathGUI qupath) {
        this.qupath = qupath;
        qupath.projectProperty().addListener((obs, before, after) -> stop());
    }

    static List<String> imageRoles(int count) {
        return switch (count) {
            case 2 -> List.of("Left", "Right");
            case 3 -> List.of("Top left", "Top right", "Bottom");
            case 4 -> List.of("Top left", "Top right", "Bottom left", "Bottom right");
            default -> throw new IllegalArgumentException("Compare requires two to four images");
        };
    }

    Dividers show(QuPathViewer base, List<String> names, List<ImageData<BufferedImage>> images,
                  Runnable onClose) throws IOException {
        stop();
        var session = new Session(base, images, onClose);
        try {
            session.attach(names);
            active = session;
            return new Dividers(session.leftRight.valueProperty(), session.upDown.valueProperty());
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
        try {
            session.detach();
        } finally {
            session.images.forEach(WipeOverlay::closeImage);
            session.onClose.run();
        }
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
        private final QuPathViewer primary;
        private final List<QuPathViewer> overlays = new ArrayList<>();
        private final List<ImageData<BufferedImage>> images;
        private final Runnable onClose;
        private final Pane base;
        private final StackPane pane = new StackPane();
        private final Slider leftRight = new Slider(0, 1, 0.5);
        private final Slider upDown = new Slider(0, 1, 0.5);
        private final DoubleBinding splitX = pane.widthProperty().multiply(leftRight.valueProperty());
        private final DoubleBinding splitY = pane.heightProperty().multiply(upDown.valueProperty());
        private final List<Runnable> removePlaneListeners = new ArrayList<>();
        private final InvalidationListener resize = obs -> resizeOverlay();
        private final ChangeListener<Number> camera = (obs, before, after) -> syncCamera();
        private final ChangeListener<Number> display = (obs, before, after) -> syncDisplay();

        Session(QuPathViewer primary, List<ImageData<BufferedImage>> images, Runnable onClose) {
            this.primary = primary;
            this.images = List.copyOf(images);
            this.onClose = onClose;
            base = primary.getView();
        }

        void attach(List<String> names) throws IOException {
            int count = names.size();
            pane.setId("ci-tools-overlay");
            pane.getStyleClass().add("ci-tools-wipe");
            pane.getStylesheets().add(WipeOverlay.class.getResource("workspace.css").toExternalForm());
            pane.setManaged(false);
            pane.setPickOnBounds(false);

            for (int i = 0; i < images.size(); i++) {
                var options = new OverlayOptions();
                options.showAnnotationsProperty().set(false);
                options.showDetectionsProperty().set(false);
                options.showTMAGridProperty().set(false);
                options.showPixelClassificationProperty().set(false);
                options.showGridProperty().set(false);
                var viewer = new QuPathViewer(qupath.getImageRegionStore(), options);
                overlays.add(viewer);
                var view = viewer.getView();
                view.setMouseTransparent(true);
                view.setMinSize(0, 0);
                viewer.setImageData(images.get(i));
                view.setClip(imageClip(i + 1, count));
                pane.getChildren().add(view);
            }

            addDividers(count);
            addToolbar(names);

            base.getChildren().add(pane);
            base.widthProperty().addListener(resize);
            base.heightProperty().addListener(resize);
            primary.addViewerListener(this);
            primary.rotationProperty().addListener(camera);
            primary.getImageDisplay().eventCountProperty().addListener(display);
            syncDisplay();
            resizeOverlay();
            syncCamera();
        }

        private Rectangle imageClip(int position, int count) {
            var clip = new Rectangle();
            if (position == 1 || position == 3) {
                clip.xProperty().bind(splitX);
                clip.widthProperty().bind(pane.widthProperty().subtract(splitX));
            } else if (count == 4) {
                clip.widthProperty().bind(splitX);
            } else {
                clip.widthProperty().bind(pane.widthProperty());
            }

            if (count == 2) {
                clip.heightProperty().bind(pane.heightProperty());
            } else if (position == 1) {
                clip.heightProperty().bind(splitY);
            } else {
                clip.yProperty().bind(splitY);
                clip.heightProperty().bind(pane.heightProperty().subtract(splitY));
            }
            return clip;
        }

        private void addDividers(int count) {
            var vertical = new Rectangle(2, 0, Color.WHITE);
            vertical.heightProperty().bind(count == 3 ? splitY : pane.heightProperty());
            vertical.translateXProperty().bind(splitX.subtract(pane.widthProperty().divide(2)));
            vertical.setMouseTransparent(true);
            StackPane.setAlignment(vertical, Pos.TOP_CENTER);
            pane.getChildren().add(vertical);

            var horizontalGrip = grip(true);
            if (count == 2) {
                pane.getChildren().add(horizontalGrip);
                return;
            }

            var horizontal = new Rectangle(0, 2, Color.WHITE);
            horizontal.widthProperty().bind(pane.widthProperty());
            horizontal.translateYProperty().bind(splitY.subtract(pane.heightProperty().divide(2)));
            horizontal.setMouseTransparent(true);
            var verticalGrip = grip(false);
            StackPane.setAlignment(verticalGrip, Pos.CENTER_LEFT);
            StackPane.setMargin(verticalGrip, new Insets(0, 0, 0, 12));
            if (count == 3) {
                // Keep the left/right handle in the upper row, where its split applies.
                horizontalGrip.translateYProperty().bind(Bindings.createDoubleBinding(() -> {
                    double halfGrip = horizontalGrip.getHeight() / 2;
                    return Math.max(halfGrip, splitY.get() / 2) - pane.getHeight() / 2;
                }, splitY, pane.heightProperty(), horizontalGrip.heightProperty()));
            } else {
                StackPane.setAlignment(horizontalGrip, Pos.BOTTOM_CENTER);
                StackPane.setMargin(horizontalGrip, new Insets(0, 0, 16, 0));
            }
            pane.getChildren().addAll(horizontal, horizontalGrip, verticalGrip);
        }

        private Label grip(boolean movesHorizontally) {
            var grip = new Label(movesHorizontally ? "↔" : "↕");
            grip.setId(movesHorizontally ? "ci-tools-divider" : "ci-tools-divider-y");
            grip.getStyleClass().add("compare-grip");
            grip.setMaxSize(StackPane.USE_PREF_SIZE, StackPane.USE_PREF_SIZE);
            grip.setCursor(movesHorizontally ? Cursor.H_RESIZE : Cursor.V_RESIZE);
            grip.setAccessibleText(movesHorizontally ? "Drag the divider to reveal the left or right image"
                    : "Drag the divider to reveal the upper or lower images");
            var translation = movesHorizontally ? grip.translateXProperty() : grip.translateYProperty();
            var split = movesHorizontally ? splitX : splitY;
            var extent = movesHorizontally ? pane.widthProperty() : pane.heightProperty();
            var gripExtent = movesHorizontally ? grip.widthProperty() : grip.heightProperty();
            // Keep the handle reachable at both ends of the slider.
            translation.bind(Bindings.createDoubleBinding(() -> {
                double halfGrip = gripExtent.get() / 2;
                double center = Math.clamp(split.get(), halfGrip, Math.max(halfGrip, extent.get() - halfGrip));
                return center - extent.get() / 2;
            }, split, extent, gripExtent));
            var slider = movesHorizontally ? leftRight : upDown;
            grip.setOnMousePressed(MouseEvent::consume);
            grip.setOnMouseDragged(event -> {
                if (event.isPrimaryButtonDown() && extent.get() > 0) {
                    var point = pane.sceneToLocal(event.getSceneX(), event.getSceneY());
                    double coordinate = movesHorizontally ? point.getX() : point.getY();
                    slider.setValue(Math.clamp(coordinate / extent.get(), 0, 1));
                }
                event.consume();
            });
            grip.setOnMouseReleased(MouseEvent::consume);
            grip.setOnMouseClicked(MouseEvent::consume);
            return grip;
        }

        private void addToolbar(List<String> imageNames) {
            boolean multipleRows = imageNames.size() > 2;
            leftRight.setId("ci-tools-slider");
            leftRight.setAccessibleText(multipleRows ? "Left / right divider" : "Comparison slider");
            leftRight.setMinWidth(45);
            HBox.setHgrow(leftRight, Priority.ALWAYS);
            var fit = CiUi.button("Fit");
            fit.setOnAction(event -> fit());
            var close = CiUi.button("Close");
            close.setId("ci-tools-stop-compare");
            close.setOnAction(event -> {
                stop();
                base.requestFocus();
            });

            var names = new GridPane();
            names.setHgap(16);
            names.setVgap(3);
            for (int i = 0; i < 2; i++) {
                var column = new ColumnConstraints();
                column.setPercentWidth(50);
                names.getColumnConstraints().add(column);
            }
            var roles = imageRoles(imageNames.size());
            for (int i = 0; i < roles.size(); i++) {
                if (i == 2 && roles.size() == 3)
                    names.add(label(roles.get(i), imageNames.get(i), Pos.TOP_CENTER), 0, 1, 2, 1);
                else
                    names.add(label(roles.get(i), imageNames.get(i), i % 2 == 0 ? Pos.TOP_LEFT : Pos.TOP_RIGHT),
                            i % 2, i / 2);
            }

            var actions = new HBox(8, leftRight, fit, close);
            actions.setAlignment(Pos.CENTER);
            var toolbar = new VBox(5, names, actions);
            if (multipleRows) {
                var leftRightLabel = new Label("Left / right");
                leftRightLabel.setLabelFor(leftRight);
                actions.getChildren().addFirst(leftRightLabel);
                upDown.setId("ci-tools-slider-y");
                upDown.setAccessibleText("Up / down divider");
                upDown.setMinWidth(45);
                HBox.setHgrow(upDown, Priority.ALWAYS);
                var upDownLabel = new Label("Up / down");
                upDownLabel.setLabelFor(upDown);
                var verticalActions = new HBox(8, upDownLabel, upDown);
                verticalActions.setAlignment(Pos.CENTER_LEFT);
                toolbar.getChildren().add(verticalActions);
            }
            toolbar.setMaxSize(900, StackPane.USE_PREF_SIZE);
            toolbar.getStyleClass().add("compare-toolbar");
            var controls = new StackPane(toolbar);
            controls.setPickOnBounds(false);
            controls.setMaxHeight(StackPane.USE_PREF_SIZE);
            StackPane.setAlignment(controls, Pos.TOP_CENTER);
            StackPane.setMargin(controls, new Insets(10, 12, 0, 12));

            attachPlane(actions, "Z slice", viewer -> viewer.getServer().nZSlices(),
                    primary.zPositionProperty(), QuPathViewer::setZPosition);
            attachPlane(actions, "Time", viewer -> viewer.getServer().nTimepoints(),
                    primary.tPositionProperty(), QuPathViewer::setTPosition);
            pane.getChildren().add(controls);
        }

        private void resizeOverlay() {
            pane.resizeRelocate(0, 0, base.getWidth(), base.getHeight());
        }

        private Label label(String side, String name, Pos alignment) {
            var label = new Label(name);
            label.setId("ci-tools-" + side.toLowerCase(Locale.ROOT).replace(' ', '-') + "-name");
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
            var source = primary.getImageDisplay();
            for (var viewer : overlays) {
                var target = viewer.getImageDisplay();
                if (target.updateFromDisplay(source))
                    continue;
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
        }

        private void attachPlane(HBox toolbar, String name, ToIntFunction<QuPathViewer> planeCount,
                                 ObservableValue<Number> primaryPosition, ObjIntConsumer<QuPathViewer> setPosition) {
            int primaryCount = planeCount.applyAsInt(primary);
            int count = Math.max(primaryCount, overlays.stream().mapToInt(planeCount).max().orElse(1));
            if (count <= 1)
                return;
            int initial = primaryPosition.getValue().intValue();
            overlays.forEach(viewer -> setPosition.accept(viewer, Math.min(initial, planeCount.applyAsInt(viewer) - 1)));
            var spinner = new Spinner<Integer>(1, count, initial + 1);
            spinner.setPrefWidth(65);
            spinner.setAccessibleText(name);
            spinner.setTooltip(new Tooltip(name));
            spinner.valueProperty().addListener((obs, before, after) -> {
                int index = after - 1;
                overlays.forEach(viewer -> setPosition.accept(viewer, Math.min(index, planeCount.applyAsInt(viewer) - 1)));
                setPosition.accept(primary, Math.min(index, primaryCount - 1));
            });
            ChangeListener<Number> changed = (obs, before, after) -> {
                if (after.intValue() != Math.min(spinner.getValue() - 1, primaryCount - 1))
                    spinner.getValueFactory().setValue(after.intValue() + 1);
            };
            primaryPosition.addListener(changed);
            removePlaneListeners.add(() -> primaryPosition.removeListener(changed));
            toolbar.getChildren().add(toolbar.getChildren().size() - 2, spinner);
        }

        private void fit() {
            int width = primary.getServer().getWidth();
            int height = primary.getServer().getHeight();
            for (var viewer : overlays) {
                width = Math.max(width, viewer.getServer().getWidth());
                height = Math.max(height, viewer.getServer().getHeight());
            }
            primary.setDownsampleFactor(Math.max(width / Math.max(1, pane.getWidth()),
                    height / Math.max(1, pane.getHeight())), -1, -1);
            primary.setCenterPixelLocation(width / 2.0, height / 2.0);
        }

        private void syncCamera() {
            for (var viewer : overlays) {
                viewer.setRotation(primary.getRotation());
                viewer.setDownsampleFactor(primary.getDownsampleFactor(), -1, -1);
                viewer.setCenterPixelLocation(primary.getCenterPixelX(), primary.getCenterPixelY());
            }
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
            primary.rotationProperty().removeListener(camera);
            primary.getImageDisplay().eventCountProperty().removeListener(display);
            primary.removeViewerListener(this);
            removePlaneListeners.forEach(Runnable::run);
            base.widthProperty().removeListener(resize);
            base.heightProperty().removeListener(resize);
            base.getChildren().remove(pane);
            for (var viewer : overlays) {
                viewer.resetImageData();
                viewer.closeViewer();
            }
        }
    }
}