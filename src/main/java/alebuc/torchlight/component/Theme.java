package alebuc.torchlight.component;

import alebuc.torchlight.model.settings.Appearance;
import javafx.application.ColorScheme;
import javafx.application.Platform;
import javafx.collections.ObservableList;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Dialog;
import javafx.scene.image.Image;
import javafx.stage.Stage;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Applies the stylesheet and the icon of Torchlight. The light or dark theme is the {@link Appearance} chosen in
 * the settings: by default it follows the color scheme of the system. Windows already shown are restyled when
 * the setting or the color scheme of the system changes.
 */
public final class Theme {

    private static final String BASE = stylesheet("torchlight.css");
    private static final String DARK = stylesheet("dark.css");

    /** The stylesheets of the windows shown so far, restyled when the appearance changes. */
    private static final List<WeakReference<ObservableList<String>>> STYLED = new ArrayList<>();
    private static Appearance appearance = Appearance.SYSTEM;
    private static boolean followingSystem;

    private Theme() {
    }

    /**
     * @return the appearance the windows are shown with
     */
    public static Appearance getAppearance() {
        return appearance;
    }

    /**
     * Chooses the appearance, and restyles the windows already shown.
     */
    public static void setAppearance(Appearance newAppearance) {
        appearance = Objects.requireNonNull(newAppearance, "appearance");
        restyle();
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
     * Styles a scene.
     */
    public static void apply(Scene scene) {
        update(scene.getStylesheets());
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
        if (!followingSystem) {
            followingSystem = true;
            Platform.getPreferences().colorSchemeProperty().addListener((_, _, _) -> restyle());
        }
        if (STYLED.stream().noneMatch(styled -> styled.get() == stylesheets)) {
            STYLED.add(new WeakReference<>(stylesheets));
        }
        style(stylesheets);
    }

    private static void restyle() {
        STYLED.removeIf(styled -> styled.get() == null);
        for (WeakReference<ObservableList<String>> styled : List.copyOf(STYLED)) {
            ObservableList<String> stylesheets = styled.get();
            if (stylesheets != null) {
                style(stylesheets);
            }
        }
    }

    private static void style(ObservableList<String> stylesheets) {
        stylesheets.removeAll(BASE, DARK);
        stylesheets.add(BASE);
        if (isDark()) {
            stylesheets.add(DARK);
        }
    }

    private static boolean isDark() {
        return switch (appearance) {
            case DARK -> true;
            case LIGHT -> false;
            case SYSTEM -> Platform.getPreferences().getColorScheme() == ColorScheme.DARK;
        };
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
