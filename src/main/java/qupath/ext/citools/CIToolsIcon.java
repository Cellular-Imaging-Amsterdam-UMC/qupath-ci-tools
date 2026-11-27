package qupath.ext.citools;

import javafx.application.Platform;
import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.stage.Stage;
import qupath.lib.common.GeneralTools;

import java.util.List;

final class CIToolsIcon {
    private static final List<Image> ICONS = List.of(draw(16), draw(32), draw(48), draw(64));

    private CIToolsIcon() {}

    static ImageView view(int size) {
        var view = new ImageView(ICONS.get(1));
        view.setFitWidth(size);
        view.setFitHeight(size);
        view.setPreserveRatio(true);
        return view;
    }

    static void apply(Stage stage) {
        stage.getIcons().setAll(ICONS);
        if (GeneralTools.isWindows()) {
            stage.setOnShown(event -> Platform.runLater(() -> {
                if (stage.isShowing())
                    WindowsCaptionIcon.apply(stage.getTitle(), ICONS.get(0), ICONS.get(1));
            }));
        }
    }

    private static Image draw(int size) {
        var canvas = new Canvas(size, size);
        var g = canvas.getGraphicsContext2D();
        g.scale(size / 48.0, size / 48.0);
        g.setFill(new LinearGradient(0, 0, 48, 48, false, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#237f6a")), new Stop(1, Color.web("#10483f"))));
        g.fillRoundRect(0, 0, 48, 48, 12, 12);
        g.setFill(Color.web("#baf4dc"));
        g.fillRoundRect(8, 12, 32, 24, 6, 6);
        g.setFill(Color.web("#54ba9b"));
        g.fillRoundRect(25, 14, 13, 20, 3, 3);
        g.setStroke(Color.web("#195c53"));
        g.setLineWidth(2);
        g.strokeLine(24, 10, 24, 38);
        g.setFill(Color.web("#195c53"));
        g.fillOval(20, 20, 8, 8);
        var parameters = new SnapshotParameters();
        parameters.setFill(Color.TRANSPARENT);
        return canvas.snapshot(parameters, null);
    }
}
