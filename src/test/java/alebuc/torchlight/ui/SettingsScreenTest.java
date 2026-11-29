package alebuc.torchlight.ui;

import alebuc.torchlight.component.SettingsWindow;
import alebuc.torchlight.component.Theme;
import alebuc.torchlight.model.settings.Appearance;
import alebuc.torchlight.store.SettingsStore;
import javafx.scene.Scene;
import javafx.scene.control.RadioButton;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.api.FxRobot;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.Start;

import java.nio.file.Files;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The settings window: a choice is applied to the open windows and saved at once.
 */
@ExtendWith(ApplicationExtension.class)
class SettingsScreenTest {

    private Stage owner;

    @Start
    void start(Stage stage) throws Exception {
        owner = stage;
        Files.deleteIfExists(SettingsStore.defaultStore().getFile());
        Theme.setAppearance(Appearance.LIGHT);
        stage.setScene(new Scene(new StackPane(), 400, 300));
        Theme.apply(stage);
        stage.show();
        SettingsWindow.show(stage);
    }

    @AfterEach
    void closeAndForget(FxRobot robot) throws Exception {
        robot.interact(() -> {
            for (Window window : List.copyOf(Window.getWindows())) {
                if (window != owner) {
                    window.hide();
                }
            }
            Theme.setAppearance(Appearance.SYSTEM);
        });
        Files.deleteIfExists(SettingsStore.defaultStore().getFile());
    }

    private static RadioButton choice(FxRobot robot, Appearance appearance) {
        return robot.lookup(".radio-button").match(node -> ((RadioButton) node).getText().equals(appearance.label()))
                .queryAs(RadioButton.class);
    }

    private boolean ownerIsDark() {
        return owner.getScene().getStylesheets().stream().anyMatch(stylesheet -> stylesheet.endsWith("dark.css"));
    }

    @Test
    void theCurrentAppearanceIsSelected(FxRobot robot) {
        assertThat(choice(robot, Appearance.LIGHT).isSelected()).isTrue();
        assertThat(choice(robot, Appearance.DARK).isSelected()).isFalse();
        assertThat(ownerIsDark()).isFalse();
    }

    @Test
    void choosingDark_restylesTheOpenWindowsAndIsSaved(FxRobot robot) {
        robot.interact(() -> choice(robot, Appearance.DARK).fire());

        assertThat(Theme.getAppearance()).isEqualTo(Appearance.DARK);
        assertThat(ownerIsDark()).isTrue();
        assertThat(SettingsStore.defaultStore().load().appearance()).isEqualTo(Appearance.DARK);

        robot.interact(() -> choice(robot, Appearance.LIGHT).fire());

        assertThat(ownerIsDark()).isFalse();
        assertThat(SettingsStore.defaultStore().load().appearance()).isEqualTo(Appearance.LIGHT);
    }

    @Test
    void showingItAgain_keepsASingleWindow(FxRobot robot) {
        robot.interact(() -> SettingsWindow.show(owner));

        assertThat(robot.listWindows().stream().filter(window -> window instanceof Stage stage
                && "Settings".equals(stage.getTitle()))).hasSize(1);
    }
}
