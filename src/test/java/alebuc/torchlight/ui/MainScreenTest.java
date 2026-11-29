package alebuc.torchlight.ui;

import alebuc.torchlight.admin.TopicAdmin;
import alebuc.torchlight.component.Theme;
import alebuc.torchlight.consumer.KafkaEventConsumer;
import alebuc.torchlight.controller.MainScreenController;
import alebuc.torchlight.model.Partition;
import alebuc.torchlight.model.Topic;
import alebuc.torchlight.producer.KafkaEventProducer;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.apache.kafka.common.errors.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.api.FxRobot;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.Start;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static alebuc.torchlight.ui.FxTestSupport.isShown;
import static alebuc.torchlight.ui.FxTestSupport.press;
import static alebuc.torchlight.ui.FxTestSupport.type;
import static alebuc.torchlight.ui.FxTestSupport.waitUntil;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The main window: the topic list and the tabs opened from it, on a cluster holding three topics.
 */
@ExtendWith(ApplicationExtension.class)
class MainScreenTest {

    private static final List<Topic> TOPICS = List.of(topic("orders", 3), topic("payments", 1), topic("_internal", 1));

    private final KafkaEventConsumer consumer = mock(KafkaEventConsumer.class);
    private final AtomicReference<Supplier<List<Topic>>> cluster = new AtomicReference<>(() -> TOPICS);
    private MainScreenController controller;
    private Stage stage;

    private static Topic topic(String name, int partitions) {
        Topic.TopicBuilder builder = Topic.builder().name(name);
        for (int partition = 0; partition < partitions; partition++) {
            builder.partition(new Partition(partition, 0, 10));
        }
        return builder.build();
    }

    @Start
    void start(Stage stage) throws Exception {
        this.stage = stage;
        when(consumer.getTopics()).thenAnswer(_ -> cluster.get().get());
        controller = new MainScreenController(consumer, mock(KafkaEventProducer.class), mock(TopicAdmin.class));
        FXMLLoader loader = new FXMLLoader(getClass().getClassLoader().getResource("ui.fxml"));
        loader.setControllerFactory(_ -> controller);
        Parent root = loader.load();
        controller.setConnection("Staging", "kafka.example.com:9093");
        Scene scene = new Scene(root, 1280, 760);
        Theme.apply(scene);
        stage.setScene(scene);
        stage.show();
    }

    @AfterEach
    void closeEverything(FxRobot robot) {
        robot.interact(() -> {
            controller.closeAllReadings();
            for (Window window : List.copyOf(Window.getWindows())) {
                if (window != stage) {
                    window.hide();
                }
            }
        });
    }

    private static TableView<Topic> table(FxRobot robot) {
        return robot.lookup("#topicsTable").query();
    }

    private static String text(FxRobot robot, String selector) {
        return robot.lookup(selector).queryAs(Label.class).getText();
    }

    private static List<String> shownNames(FxRobot robot) {
        return table(robot).getItems().stream().map(Topic::getName).toList();
    }

    @Test
    void topics_areListedWithoutTheInternalOnes_andCounted(FxRobot robot) {
        waitUntil(() -> table(robot).getItems().size() == 2);

        assertThat(shownNames(robot)).containsExactly("orders", "payments");
        assertThat(text(robot, "#summaryLabel")).isEqualTo("2 topics · 4 partitions");
        assertThat(text(robot, "#connectionName")).isEqualTo("Staging");
        assertThat(text(robot, "#connectionAddress")).isEqualTo("kafka.example.com:9093");
    }

    @Test
    void showInternalTopics_addsThem(FxRobot robot) {
        waitUntil(() -> table(robot).getItems().size() == 2);
        CheckBox showInternal = robot.lookup("#showHiddenTopicsCheckbox").query();

        robot.interact(() -> showInternal.setSelected(true));

        assertThat(shownNames(robot)).containsExactly("_internal", "orders", "payments");
        assertThat(text(robot, "#summaryLabel")).isEqualTo("3 topics · 5 partitions");
    }

    @Test
    void search_filtersTheTopicsIgnoringCase(FxRobot robot) {
        waitUntil(() -> table(robot).getItems().size() == 2);

        type(robot, "#topicSearchField", "PAY");

        assertThat(shownNames(robot)).containsExactly("payments");
        assertThat(text(robot, "#summaryLabel")).endsWith("1 shown");
    }

    @Test
    void refresh_failing_keepsTheListAndExplains_thenRecovers(FxRobot robot) {
        waitUntil(() -> table(robot).getItems().size() == 2);
        cluster.set(() -> {
            throw new TimeoutException("Timeout expired while fetching topic metadata");
        });

        press(robot, "#refreshButton");

        waitUntil(() -> isShown(robot, "#loadErrorBox"));
        assertThat(text(robot, "#loadErrorLabel")).contains("did not answer in time", "last one loaded");
        assertThat(shownNames(robot)).containsExactly("orders", "payments");

        cluster.set(() -> List.of(topic("orders", 3)));
        waitUntil(() -> !robot.lookup("#refreshButton").queryAs(Button.class).isDisabled());
        press(robot, "#refreshButton");

        waitUntil(() -> table(robot).getItems().size() == 1);
        assertThat(isShown(robot, "#loadErrorBox")).isFalse();
    }

    @Test
    void consumeAndProduce_openOneTabEachPerTopic(FxRobot robot) {
        waitUntil(() -> table(robot).getItems().size() == 2);
        TabPane tabs = robot.lookup("#mainTabs").query();
        Button consume = robot.lookup(".topics-table .button").match(node -> ((Button) node).getText().equals("Consume"))
                .queryAs(Button.class);
        Button produce = robot.lookup(".topics-table .button").match(node -> ((Button) node).getText().equals("Produce"))
                .queryAs(Button.class);

        robot.interact(consume::fire);
        robot.interact(produce::fire);
        robot.interact(produce::fire);

        assertThat(tabs.getTabs()).extracting(tab -> tab.getText())
                .containsExactly("Topics", "orders", "Produce · orders");
    }

    @Test
    void newTopicAndSettings_openTheirWindows(FxRobot robot) {
        waitUntil(() -> table(robot).getItems().size() == 2);

        press(robot, "#newTopicButton");
        waitUntil(() -> robot.listWindows().stream().anyMatch(window -> window instanceof Stage opened
                && "New topic".equals(opened.getTitle())));

        robot.interact(() -> robot.lookup("#cancelTopicButton").queryAs(Button.class).fire());
        press(robot, "#settingsButton");
        waitUntil(() -> robot.listWindows().stream().anyMatch(window -> window instanceof Stage opened
                && "Settings".equals(opened.getTitle())));
    }
}
