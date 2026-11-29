package alebuc.torchlight.ui;

import alebuc.torchlight.admin.TopicAdmin;
import alebuc.torchlight.component.CreateTopicDialog;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.apache.kafka.common.errors.InvalidReplicationFactorException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.api.FxRobot;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.Start;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static alebuc.torchlight.ui.FxTestSupport.press;
import static alebuc.torchlight.ui.FxTestSupport.type;
import static alebuc.torchlight.ui.FxTestSupport.waitUntil;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * The window creating a topic, on a cluster that already holds a topic named "orders".
 */
@ExtendWith(ApplicationExtension.class)
class CreateTopicDialogTest {

    private final TopicAdmin topicAdmin = mock(TopicAdmin.class);
    private final AtomicReference<String> created = new AtomicReference<>();
    private Stage owner;

    @Start
    void start(Stage stage) {
        owner = stage;
        stage.setScene(new Scene(new StackPane(), 400, 300));
        stage.show();
        CreateTopicDialog.show(stage, topicAdmin, List.of("orders"), created::set);
    }

    @AfterEach
    void closeTheDialog(FxRobot robot) {
        robot.interact(() -> {
            for (Window window : List.copyOf(Window.getWindows())) {
                if (window != owner) {
                    window.hide();
                }
            }
        });
    }

    private static String error(FxRobot robot) {
        return robot.lookup("#createTopicError").queryAs(Label.class).getText();
    }

    private boolean dialogIsOpen(FxRobot robot) {
        return robot.listWindows().stream().anyMatch(window -> window instanceof Stage stage
                && "New topic".equals(stage.getTitle()));
    }

    @Test
    void create_validForm_createsTheTopicThenClosesAndReportsIt(FxRobot robot) {
        type(robot, "#topicNameField", "  payments.v1 ");
        Spinner<Integer> partitions = robot.lookup("#partitionsSpinner").query();
        robot.interact(() -> partitions.getEditor().setText("6"));

        press(robot, "#createTopicButton");

        waitUntil(() -> "payments.v1".equals(created.get()));
        verify(topicAdmin).createTopic("payments.v1", 6, (short) 1);
        assertThat(dialogIsOpen(robot)).isFalse();
    }

    @Test
    void create_illegalOrExistingName_isRefusedBeforeAskingTheCluster(FxRobot robot) {
        press(robot, "#createTopicButton");
        assertThat(error(robot)).isEqualTo("Give the topic a name.");

        type(robot, "#topicNameField", "my topic");
        assertThat(error(robot)).as("cleared while the name is corrected").isEmpty();
        press(robot, "#createTopicButton");
        assertThat(error(robot)).contains("letters, digits");

        type(robot, "#topicNameField", "orders");
        press(robot, "#createTopicButton");
        assertThat(error(robot)).contains("already exists");

        verify(topicAdmin, never()).createTopic(anyString(), anyInt(), anyShort());
        assertThat(dialogIsOpen(robot)).isTrue();
    }

    @Test
    void create_notANumberOfPartitions_isRefused(FxRobot robot) {
        type(robot, "#topicNameField", "payments");
        Spinner<Integer> partitions = robot.lookup("#partitionsSpinner").query();
        robot.interact(() -> partitions.getEditor().setText("many"));

        press(robot, "#createTopicButton");

        assertThat(error(robot)).startsWith("Partitions:");
        verify(topicAdmin, never()).createTopic(anyString(), anyInt(), anyShort());
    }

    @Test
    void create_refusedByTheCluster_staysOpenAndExplains(FxRobot robot) {
        doThrow(new InvalidReplicationFactorException("Unable to replicate the partition 3 time(s)"))
                .when(topicAdmin).createTopic(anyString(), anyInt(), anyShort());
        type(robot, "#topicNameField", "payments");
        Spinner<Integer> copies = robot.lookup("#copiesSpinner").query();
        robot.interact(() -> copies.getEditor().setText("3"));

        press(robot, "#createTopicButton");

        waitUntil(() -> !error(robot).isEmpty());
        assertThat(error(robot)).contains("fewer brokers");
        assertThat(dialogIsOpen(robot)).isTrue();
        assertThat(created.get()).isNull();
    }
}
