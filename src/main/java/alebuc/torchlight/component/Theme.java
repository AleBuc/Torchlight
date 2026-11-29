package alebuc.torchlight.component;

import javafx.application.ColorScheme;
import javafx.application.Platform;
import javafx.collections.ObservableList;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Dialog;
import javafx.scene.image.Image;
import javafx.stage.Stage;

import java.util.Objects;
import java.util.stream.Stream;

/**
 * Applies the stylesheet and the icon of Torchlight. The light or dark theme follows the color scheme of the
 * system, also when it changes while the application runs.
 */
public final class Theme {

    private static final String BASE = stylesheet("torchlight.css");
    private static final String DARK = stylesheet("dark.css");

    private Theme() {
    }

    /**
     * Styles a window and gives it the application icon.
     */
    public static void apply(Stage stage) {
        stage.getIcons().setAll(icons());
        if (stage.getScene() != null) {
            apply(stage.getScene());
        }
    }

    /**
     * Styles a scene, and keeps it in line with the color scheme of the system.
     */
    public static void apply(Scene scene) {
        update(scene.getStylesheets());
        Platform.getPreferences().colorSchemeProperty().addListener((_, _, _) -> update(scene.getStylesheets()));
    }

    /**
     * Styles a dialog, such as an alert, and gives it the application icon.
     */
    public static void apply(Dialog<?> dialog) {
        update(dialog.getDialogPane().getStylesheets());
        if (dialog.getDialogPane().getScene() != null
                && dialog.getDialogPane().getScene().getWindow() instanceof Stage stage) {
            stage.getIcons().setAll(icons());
        }
    }

    /**
     * Styles a node shown in its own scene later on.
     */
    public static void apply(Parent parent) {
        update(parent.getStylesheets());
    }

    private static void update(ObservableList<String> stylesheets) {
        stylesheets.removeAll(BASE, DARK);
        stylesheets.add(BASE);
        if (Platform.getPreferences().getColorScheme() == ColorScheme.DARK) {
            stylesheets.add(DARK);
        }
    }

    private static Image[] icons() {
        return Stream.of(16, 32, 48, 64, 128, 256)
                .map(size -> new Image(resource("icons/torchlight-" + size + ".png")))
                .toArray(Image[]::new);
    }

    private static String stylesheet(String name) {
        return resource("styles/" + name);
    }

    private static String resource(String path) {
        return Objects.requireNonNull(Theme.class.getClassLoader().getResource(path), path).toExternalForm();
    }
}
