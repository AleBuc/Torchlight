package alebuc.torchlight.component;

import alebuc.torchlight.model.settings.Appearance;
import alebuc.torchlight.model.settings.Settings;
import alebuc.torchlight.store.SettingsStore;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.Window;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;

/**
 * The window of the settings. A choice is applied to every window and saved as soon as it is made, so the window
 * has nothing to confirm: it is only closed.
 */
@Slf4j
public final class SettingsWindow {

    private static final SettingsStore STORE = SettingsStore.defaultStore();
    private static Stage shown;

    private SettingsWindow() {
    }

    /**
     * Applies the saved settings. Called once, before the first window is shown.
     */
    public static void applySavedSettings() {
        Theme.setAppearance(STORE.load().appearance());
    }

    /**
     * Shows the settings, or brings their window to the front if it is already open.
     *
     * @param owner the window the settings were opened from
     */
    public static void show(Window owner) {
        if (shown != null) {
            shown.toFront();
            shown.requestFocus();
            return;
        }
        Stage stage = new Stage();
        stage.setTitle("Settings");
        stage.setScene(new Scene(content(stage)));
        stage.setResizable(false);
        if (owner != null) {
            stage.initOwner(owner);
        }
        Theme.apply(stage);
        stage.setOnHidden(_ -> shown = null);
        shown = stage;
        stage.show();
    }

    private static VBox content(Stage stage) {
        Label title = new Label("Settings");
        title.getStyleClass().add("form-title");

        Label appearanceLabel = new Label("Appearance");
        appearanceLabel.getStyleClass().add("field-label");
        Label error = new Label();
        error.getStyleClass().add("field-error");
        error.setWrapText(true);
        error.setMinHeight(Region.USE_PREF_SIZE);
        error.setVisible(false);
        error.setManaged(false);

        ToggleGroup group = new ToggleGroup();
        VBox choices = new VBox(10.0);
        for (Appearance appearance : Appearance.values()) {
            RadioButton choice = new RadioButton(appearance.label());
            choice.setUserData(appearance);
            choice.setToggleGroup(group);
            choice.setSelected(appearance == Theme.getAppearance());
            choices.getChildren().add(choice);
        }
        group.selectedToggleProperty().addListener((_, _, selected) -> {
            if (selected != null) {
                choose((Appearance) selected.getUserData(), error);
            }
        });

        Label location = new Label("Saved in " + STORE.getFile());
        location.getStyleClass().add("muted");
        location.setWrapText(true);
        location.setMinHeight(Region.USE_PREF_SIZE);

        Button close = new Button("Close");
        close.setCancelButton(true);
        close.setOnAction(_ -> stage.close());
        HBox actions = new HBox(close);
        actions.setAlignment(Pos.CENTER_RIGHT);

        VBox appearanceField = new VBox(10.0, appearanceLabel, choices, error);
        VBox root = new VBox(20.0, title, appearanceField, location, actions);
        root.setPadding(new Insets(24.0, 28.0, 20.0, 28.0));
        root.setPrefWidth(420.0);
        root.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                stage.close();
            }
        });
        return root;
    }

    /**
     * Applies the appearance at once, then saves it: a failed save keeps it for this run and says so.
     */
    private static void choose(Appearance appearance, Label error) {
        Theme.setAppearance(appearance);
        boolean saved = true;
        try {
            STORE.save(new Settings(appearance));
        } catch (IOException e) {
            log.error("Could not write the settings to {}", STORE.getFile(), e);
            error.setText("The appearance could not be saved to " + STORE.getFile()
                    + ". It is applied until Torchlight is closed.");
            saved = false;
        }
        error.setVisible(!saved);
        error.setManaged(!saved);
        if (error.getScene() != null && error.getScene().getWindow() != null) {
            error.getScene().getWindow().sizeToScene();
        }
    }
}
