package alebuc.torchlight.ui;

import alebuc.torchlight.component.Theme;
import alebuc.torchlight.model.login.Login;
import alebuc.torchlight.model.login.LoginType;
import alebuc.torchlight.store.LoginProfileStore;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.api.FxRobot;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.Start;

import java.io.IOException;
import java.nio.file.Files;
import java.util.prefs.Preferences;

import static alebuc.torchlight.ui.FxTestSupport.isShown;
import static alebuc.torchlight.ui.FxTestSupport.press;
import static alebuc.torchlight.ui.FxTestSupport.type;
import static alebuc.torchlight.ui.FxTestSupport.waitUntil;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The connection window, with two saved profiles. The profiles live in the scratch home directory of the tests.
 */
@ExtendWith(ApplicationExtension.class)
class LoginScreenTest {

    private final LoginProfileStore store = LoginProfileStore.defaultStore();

    @Start
    void start(Stage stage) throws Exception {
        Files.deleteIfExists(store.getFile());
        Preferences.userNodeForPackage(alebuc.torchlight.controller.LoginController.class).clear();
        store.save(new Login("local", "localhost", 9092, LoginType.NONE, null, false, null));
        store.save(new Login("staging", "kafka.staging.example.com", 9093, LoginType.SASL_SCRAM_SHA_512, "torchlight",
                true, null));
        Parent root = new FXMLLoader(getClass().getClassLoader().getResource("login.fxml")).load();
        Scene scene = new Scene(root, 960, 680);
        Theme.apply(scene);
        stage.setScene(scene);
        stage.show();
    }

    private static String field(FxRobot robot, String selector) {
        return robot.lookup(selector).queryAs(TextField.class).getText();
    }

    private static ListView<Login> profiles(FxRobot robot) {
        return robot.lookup("#profileListView").query();
    }

    @Test
    void withoutLastProfile_theFormPointsToALocalCluster(FxRobot robot) {
        assertThat(profiles(robot).getItems()).extracting(Login::name).containsExactly("local", "staging");
        assertThat(field(robot, "#hostname")).isEqualTo("localhost");
        assertThat(field(robot, "#port")).isEqualTo("9092");
        assertThat(field(robot, "#profileName")).isEmpty();
    }

    @Test
    void selectingAProfile_fillsTheForm_andNewProfileClearsIt(FxRobot robot) {
        robot.interact(() -> profiles(robot).getSelectionModel().select(1));

        assertThat(field(robot, "#profileName")).isEqualTo("staging");
        assertThat(field(robot, "#hostname")).isEqualTo("kafka.staging.example.com");
        assertThat(field(robot, "#port")).isEqualTo("9093");
        assertThat(field(robot, "#username")).isEqualTo("torchlight");
        assertThat(field(robot, "#secret")).as("the password is never saved").isEmpty();

        press(robot, "#newProfileButton");

        assertThat(field(robot, "#profileName")).isEmpty();
        assertThat(field(robot, "#hostname")).isEqualTo("localhost");
    }

    @Test
    void saveAndConnect_incompleteForm_saysWhatIsMissingAndSavesNothing(FxRobot robot) throws IOException {
        type(robot, "#hostname", "");
        type(robot, "#port", "kafka");

        press(robot, "#saveAndConnectButton");

        assertThat(isShown(robot, "#profileNameError")).isTrue();
        assertThat(robot.lookup("#addressError").queryAs(Label.class).getText())
                .contains("Enter the host", "The port is a number");
        assertThat(store.findAll()).hasSize(2);

        type(robot, "#port", "9092");
        assertThat(isShown(robot, "#addressError")).as("cleared as soon as the form changes").isFalse();
    }

    @Test
    void connect_unknownHost_explainsItBesideTheAddress(FxRobot robot) {
        type(robot, "#hostname", "no-such-host.invalid");

        press(robot, "#connectButton");

        waitUntil(() -> isShown(robot, "#addressError"));
        assertThat(robot.lookup("#addressError").queryAs(Label.class).getText()).contains("no-such-host.invalid");
        assertThat(isShown(robot, "#errorDetailsLink")).isTrue();
        assertThat(isShown(robot, "#connectButton")).isTrue();
    }

    @Test
    void saveAndConnect_savesTheProfile_andTheAttemptCanBeCancelled(FxRobot robot) throws IOException {
        type(robot, "#profileName", "unreachable");
        // Nothing listens on this port: the attempt lasts until it is cancelled.
        type(robot, "#port", "1");

        press(robot, "#saveAndConnectButton");

        waitUntil(() -> isShown(robot, "#cancelConnectionButton"));
        assertThat(store.findAll()).extracting(Login::name).containsExactly("local", "staging", "unreachable");
        assertThat(profiles(robot).getItems()).hasSize(3);
        assertThat(isShown(robot, "#connectButton")).isFalse();

        press(robot, "#cancelConnectionButton");

        waitUntil(() -> isShown(robot, "#connectButton"));
        assertThat(isShown(robot, "#cancelConnectionButton")).isFalse();
    }

    @Test
    void deleteProfile_afterConfirmation_removesIt(FxRobot robot) throws IOException {
        robot.interact(() -> profiles(robot).getSelectionModel().select(0));
        ButtonBase delete = robot.lookup("#deleteProfileButton").queryAs(ButtonBase.class);

        // The confirmation is a modal dialog: firing the button returns only once it is answered.
        Platform.runLater(delete::fire);
        waitUntil(() -> robot.lookup(".dialog-pane .button").tryQuery().isPresent());
        Button confirm = robot.lookup(".dialog-pane .button")
                .match(node -> ((Button) node).getText().equals("Delete profile")).queryAs(Button.class);
        robot.interact(confirm::fire);

        waitUntil(() -> profiles(robot).getItems().size() == 1);
        assertThat(store.findAll()).extracting(Login::name).containsExactly("staging");
    }
}
