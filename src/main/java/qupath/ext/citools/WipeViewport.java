package qupath.ext.citools;

import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Rectangle;
import qupath.lib.gui.QuPathGUI;
import qupath.lib.gui.viewer.OverlayOptions;
import qupath.lib.gui.viewer.QuPathViewer;
import qupath.lib.images.ImageData;

import java.awt.image.BufferedImage;
import java.io.IOException;

/** Two tiled QuPath renderers share one view of image coordinates. */
final class WipeViewport extends StackPane {
    private final QuPathViewer left;
    private final QuPathViewer right;
    private final DoubleProperty divider = new SimpleDoubleProperty(0.5);
    private boolean ready;
    private boolean fit = true;
    private double centerX, centerY, downsample = 1, dragX, dragY;

    WipeViewport(QuPathGUI qupath) {
        getStyleClass().add("compare-viewport");
        setMinSize(0, 200);
        setId("ci-tools-viewport");

        var overlay = new OverlayOptions();
        overlay.showAnnotationsProperty().set(false);
        overlay.showDetectionsProperty().set(false);
        overlay.showTMAGridProperty().set(false);
        overlay.showPixelClassificationProperty().set(false);
        left = new QuPathViewer(qupath.getImageRegionStore(), overlay);
        right = new QuPathViewer(qupath.getImageRegionStore(), overlay);
        left.getView().setMouseTransparent(true);
        right.getView().setMouseTransparent(true);
        left.getView().setMinSize(0, 0);
        right.getView().setMinSize(0, 0);
        left.placeholderTextProperty().set("");
        right.placeholderTextProperty().set("");

        var clip = new Rectangle();
        clip.widthProperty().bind(widthProperty().multiply(divider));
        clip.heightProperty().bind(heightProperty());
        left.getView().setClip(clip);

        var line = new Rectangle(2, 0, javafx.scene.paint.Color.WHITE);
        line.heightProperty().bind(heightProperty());
        line.translateXProperty().bind(widthProperty().multiply(divider.subtract(0.5)));
        line.setMouseTransparent(true);
        var grip = new Label("↔");
        grip.setId("ci-tools-divider");
        grip.getStyleClass().add("compare-grip");
        grip.setMaxSize(USE_PREF_SIZE, USE_PREF_SIZE);
        grip.setCursor(Cursor.H_RESIZE);
        grip.setAccessibleText("Drag the divider to reveal the left or right image");
        grip.translateXProperty().bind(line.translateXProperty());
        grip.setOnMousePressed(event -> event.consume());
        grip.setOnMouseDragged(event -> {
            if (getWidth() > 0)
                divider.set(Math.clamp(sceneToLocal(event.getSceneX(), event.getSceneY()).getX() / getWidth(), 0, 1));
            event.consume();
        });
        grip.setOnMouseReleased(event -> event.consume());
        line.visibleProperty().bind(grip.visibleProperty());
        grip.visibleProperty().bind(widthProperty().greaterThan(0).and(left.imageDataProperty().isNotNull())
                .and(right.imageDataProperty().isNotNull()));

        setAlignment(Pos.CENTER);
        getChildren().addAll(right.getView(), left.getView(), line, grip);
        setOnMousePressed(event -> {
            dragX = event.getX();
            dragY = event.getY();
        });
        setOnMouseDragged(event -> {
            if (!ready || !event.isPrimaryButtonDown())
                return;
            fit = false;
            centerX -= (event.getX() - dragX) * downsample;
            centerY -= (event.getY() - dragY) * downsample;
            dragX = event.getX();
            dragY = event.getY();
            applyView();
        });
        setOnScroll(event -> {
            if (!ready || event.getDeltaY() == 0)
                return;
            fit = false;
            double previous = downsample;
            downsample = Math.clamp(previous * Math.pow(1.002, -event.getDeltaY()), 0.125,
                    Math.max(1, fitDownsample() * 8));
            centerX += (event.getX() - getWidth() / 2) * (previous - downsample);
            centerY += (event.getY() - getHeight() / 2) * (previous - downsample);
            applyView();
            event.consume();
        });
    }

    DoubleProperty dividerProperty() {
        return divider;
    }

    void images(ImageData<BufferedImage> a, ImageData<BufferedImage> b) throws IOException {
        ready = false;
        left.setImageData(a);
        right.setImageData(b);
        ready = a != null && b != null;
        divider.set(0.5);
        fitImages();
    }

    void plane(int z, int t) {
        if (ready) {
            for (var viewer : new QuPathViewer[]{left, right}) {
                viewer.setZPosition(Math.min(z, viewer.getServer().nZSlices() - 1));
                viewer.setTPosition(Math.min(t, viewer.getServer().nTimepoints() - 1));
            }
        }
    }

    void fitImages() {
        fit = true;
        if (ready) {
            centerX = Math.max(left.getServer().getWidth(), right.getServer().getWidth()) / 2.0;
            centerY = Math.max(left.getServer().getHeight(), right.getServer().getHeight()) / 2.0;
            downsample = fitDownsample();
            applyView();
        }
    }

    @Override
    protected void layoutChildren() {
        super.layoutChildren();
        if (fit)
            fitImages();
    }

    private double fitDownsample() {
        return Math.max(Math.max(left.getServer().getWidth(), right.getServer().getWidth()) / Math.max(1, getWidth()),
                Math.max(left.getServer().getHeight(), right.getServer().getHeight()) / Math.max(1, getHeight()));
    }

    private void applyView() {
        for (var viewer : new QuPathViewer[]{left, right}) {
            viewer.setDownsampleFactor(downsample);
            viewer.setCenterPixelLocation(centerX, centerY);
        }
    }

    void dispose() {
        ready = false;
        left.closeViewer();
        right.closeViewer();
    }
}
