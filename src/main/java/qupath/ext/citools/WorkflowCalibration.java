package qupath.ext.citools;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import qupath.lib.gui.QuPathGUI;
import qupath.lib.images.ImageData;
import qupath.lib.images.servers.ImageServerMetadata;
import qupath.lib.projects.Project;
import qupath.lib.projects.ProjectImageEntry;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.*;

public final class WorkflowCalibration {
    record Settings(double x, double y, Double z, Double frameSeconds) {
        Settings {
            requirePositive(x, "X pixel size");
            requirePositive(y, "Y pixel size");
            if (z != null) requirePositive(z, "Z spacing");
            if (frameSeconds != null) requirePositive(frameSeconds, "Frame interval");
        }
    }
    private static final Gson JSON = new Gson();

    private static void requirePositive(double value, String name) {
        if (!Double.isFinite(value) || value <= 0)
            throw new IllegalArgumentException(name + " must be a positive finite number.");
    }

    public static JsonObject configure(QuPathGUI gui, ImageData<BufferedImage> image, JsonObject old) {
        return configure(gui, gui.getStage(), image, old);
    }

    public static JsonObject configure(QuPathGUI gui, javafx.stage.Window owner,
                                       ImageData<BufferedImage> image, JsonObject old) {
        var inputs = new CalibrationPane(image);
        if (!old.isEmpty()) inputs.load(JSON.fromJson(old, Settings.class));
        var dialog = CiUi.<Settings>dialog();
        dialog.initOwner(owner);
        if (owner != gui.getStage()) dialog.initModality(javafx.stage.Modality.NONE);
        dialog.setTitle("CI Tools · Calibration · Workflow settings");
        dialog.getDialogPane().setContent(inputs);
        var save = new ButtonType("Save step", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(save, ButtonType.CANCEL);
        var saveButton = dialog.getDialogPane().lookupButton(save);
        saveButton.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            try { dialog.getDialogPane().setUserData(inputs.settings()); }
            catch (IllegalArgumentException error) { inputs.report(error.getMessage()); event.consume(); }
        });
        dialog.setResultConverter(type -> type == save ? (Settings)dialog.getDialogPane().getUserData() : null);
        return dialog.showAndWait().map(settings -> JSON.toJsonTree(settings).getAsJsonObject()).orElse(null);
    }

    static void apply(ImageData<BufferedImage> data, Settings settings) {
        var server = data.getServer();
        var builder = new ImageServerMetadata.Builder(server.getMetadata()).pixelSizeMicrons(settings.x(), settings.y());
        if (settings.z() != null) builder.zSpacingMicrons(settings.z());
        if (settings.frameSeconds() != null) {
            var times = new double[server.nTimepoints()];
            for (int t = 0; t < times.length; t++) {
                times[t] = t * settings.frameSeconds();
                if (!Double.isFinite(times[t])) throw new IllegalArgumentException("The frame interval is too large.");
            }
            builder.timepoints(TimeUnit.SECONDS, times);
        }
        data.updateServerMetadata(builder.build());
    }

    public static List<ProjectImageEntry<BufferedImage>> run(QuPathGUI gui, Project<BufferedImage> project,
              List<ProjectImageEntry<BufferedImage>> entries, JsonObject config, Path folder,
              BooleanSupplier cancelled, BiConsumer<Double, String> progress) throws Exception {
        if (config.isEmpty()) throw new IllegalArgumentException("Configure X and Y in the Calibration step.");
        var settings = JSON.fromJson(config, Settings.class);
        for (int i = 0; i < entries.size(); i++) {
            if (cancelled.getAsBoolean()) throw new CancellationException();
            var entry = entries.get(i);
            var data = entry.readImageData();
            try (var server = data.getServer()) {
                var save = new FutureTask<Void>(() -> {
                    if (cancelled.getAsBoolean() || gui != null && gui.getProject() != project) throw new CancellationException();
                    var active = gui == null ? null : gui.getImageData();
                    boolean same = active != null && entry.equals(project.getEntry(active));
                    if (same && active.isChanged())
                        throw new IllegalStateException("Save the active image before changing its calibration.");
                    apply(data, settings);
                    entry.saveImageData(data);
                    if (same) {
                        apply(active, settings);
                        active.setChanged(false);
                    }
                    return null;
                });
                if (gui == null) save.run(); else Platform.runLater(save);
                save.get();
            }
            progress.accept((i + 1.0) / entries.size(), entry.getImageName() + " · Calibration saved");
        }
        return entries;
    }

    static VBox tab(QuPathGUI gui) {
        var data = gui.getImageData();
        var pane = new CalibrationPane(data);
        var action = CiUi.button("Apply calibration");
        action.getStyleClass().add("ci-tools-primary");
        action.setDisable(data == null);
        action.setOnAction(event -> {
            try {
                var live = gui.getImageData();
                if (live == null) throw new IllegalArgumentException("Open an image to calibrate.");
                apply(live, pane.settings());
                pane.report("Calibration applied. Save the image data to keep the change in your project.");
            } catch (IllegalArgumentException error) {
                pane.report(error.getMessage());
            }
        });
        var footer = new javafx.scene.layout.HBox(action);
        footer.setAlignment(javafx.geometry.Pos.CENTER_RIGHT);
        return new VBox(9, pane, footer);
    }

    private static final class CalibrationPane extends VBox {
        private final TextField x = field("Pixel width in micrometers");
        private final TextField y = field("Pixel height in micrometers");
        private final TextField z = field("Z spacing in micrometers");
        private final TextField time = field("Frame interval in seconds");
        private final Label status = new Label();

        CalibrationPane(ImageData<BufferedImage> data) {
            super(9);
            getStyleClass().add("compare-body");
            var grid = new GridPane(12, 7);
            grid.getStyleClass().add("compare-card");
            row(grid, 0, "X pixel size (µm)", x);
            row(grid, 1, "Y pixel size (µm)", y);
            row(grid, 2, "Z spacing (µm)", z);
            row(grid, 3, "Frame interval (s)", time);
            z.setPromptText("Keep current Z spacing");
            time.setPromptText("Keep current timepoints");
            var text = new Label("Set the physical pixel size. Z spacing and frame interval are optional.");
            text.setWrapText(true);
            status.setWrapText(true);
            getChildren().addAll(text, grid, status);
            if (data != null) {
                var cal = data.getServer().getPixelCalibration();
                if (cal.hasPixelSizeMicrons()) {
                    x.setText(Double.toString(cal.getPixelWidthMicrons()));
                    y.setText(Double.toString(cal.getPixelHeightMicrons()));
                }
                if (cal.hasZSpacingMicrons()) z.setPromptText("Keep " + cal.getZSpacingMicrons() + " µm");
            }
        }

        private static TextField field(String name) {
            var control = new TextField();
            control.setAccessibleText(name);
            GridPane.setHgrow(control, javafx.scene.layout.Priority.ALWAYS);
            return control;
        }
        private static void row(GridPane grid, int i, String label, TextField field) {
            var name = new Label(label);
            name.setLabelFor(field);
            grid.addRow(i, name, field);
        }

        private static Double number(TextField field, String label, boolean optional) {
            if (optional && field.getText().isBlank()) return null;
            try {
                double value = Double.parseDouble(field.getText().strip().replace(',', '.'));
                requirePositive(value, label);
                return value;
            } catch (NumberFormatException error) {
                throw new IllegalArgumentException("Enter a number for " + label + ".");
            }
        }

        Settings settings() {
            return new Settings(number(x, "X pixel size", false), number(y, "Y pixel size", false),
                    number(z, "Z spacing", true), number(time, "Frame interval", true));
        }

        void load(Settings settings) {
            x.setText(Double.toString(settings.x()));
            y.setText(Double.toString(settings.y()));
            z.setText(settings.z() == null ? "" : settings.z().toString());
            time.setText(settings.frameSeconds() == null ? "" : settings.frameSeconds().toString());
        }

        void report(String message) { status.setText(message); }
    }

    private WorkflowCalibration() {}
}
