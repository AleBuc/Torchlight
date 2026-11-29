package alebuc.torchlight.ui;

import alebuc.torchlight.component.Theme;
import alebuc.torchlight.consumer.KafkaEventConsumer;
import alebuc.torchlight.consumer.ReadBatch;
import alebuc.torchlight.consumer.TopicReading;
import alebuc.torchlight.controller.ConsumerController;
import alebuc.torchlight.model.DataType;
import alebuc.torchlight.model.Event;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.stage.Stage;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.apache.kafka.common.record.TimestampType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.api.FxRobot;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.Start;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import static alebuc.torchlight.ui.FxTestSupport.isShown;
import static alebuc.torchlight.ui.FxTestSupport.press;
import static alebuc.torchlight.ui.FxTestSupport.type;
import static alebuc.torchlight.ui.FxTestSupport.waitUntil;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

/**
 * The tab reading a topic, with a consumer that publishes six messages then waits, like a live reading.
 */
@ExtendWith(ApplicationExtension.class)
class ConsumerScreenTest {

    private static final int MESSAGES = 6;

    private final KafkaEventConsumer consumer = mock(KafkaEventConsumer.class);
    private ConsumerController controller;

    @Start
    void start(Stage stage) throws Exception {
        doAnswer(invocation -> {
            TopicReading reading = invocation.getArgument(0);
            DataType keyType = invocation.getArgument(3);
            DataType valueType = invocation.getArgument(4);
            Consumer<ReadBatch> onBatch = invocation.getArgument(5);
            List<Event> events = new ArrayList<>();
            for (int i = 0; i < MESSAGES; i++) {
                byte[] key = ("order-" + i % 2).getBytes(StandardCharsets.UTF_8);
                byte[] value = ("{\"id\":" + i + "}").getBytes(StandardCharsets.UTF_8);
                events.add(new Event(new ConsumerRecord<>("orders", 0, i, 1_794_955_179_128L + i,
                        TimestampType.CREATE_TIME, key.length, value.length, key, value, new RecordHeaders(),
                        Optional.empty()), keyType, valueType));
            }
            onBatch.accept(new ReadBatch(MESSAGES, events));
            while (!reading.isStopped()) {
                Thread.sleep(20);
            }
            return null;
        }).when(consumer).processEvents(any(), any(), any(), any(), any(), any());
        controller = new ConsumerController("orders", consumer);
        Scene scene = new Scene((javafx.scene.Parent) controller.getContent(), 1200, 700);
        Theme.apply(scene);
        stage.setScene(scene);
        stage.show();
    }

    @AfterEach
    void stopReading(FxRobot robot) {
        robot.interact(controller::close);
    }

    private static ListView<Event> list(FxRobot robot) {
        return robot.lookup("#eventListView").query();
    }

    private static String text(FxRobot robot, String selector) {
        return robot.lookup(selector).queryAs(Label.class).getText();
    }

    private void startReading(FxRobot robot) {
        press(robot, "#consumeButton");
        waitUntil(() -> list(robot).getItems().size() == MESSAGES);
    }

    @Test
    void consume_listsTheMessagesAndCountsThem(FxRobot robot) {
        assertThat(text(robot, "#topicName")).isEqualTo("orders");

        startReading(robot);

        assertThat(text(robot, "#countersLabel")).isEqualTo("6 shown · 6 matched · 6 read");
        assertThat(robot.lookup("#consumeButton").queryAs(Button.class).getText()).isEqualTo("Pause");
        assertThat(isShown(robot, "#failureBanner")).isFalse();
    }

    @Test
    void pauseThenResume_changesTheAction(FxRobot robot) {
        startReading(robot);
        Button consume = robot.lookup("#consumeButton").queryAs(Button.class);

        press(robot, "#consumeButton");
        waitUntil(() -> consume.getText().equals("Resume"));

        press(robot, "#consumeButton");
        waitUntil(() -> consume.getText().equals("Pause"));
    }

    @Test
    void find_keepsOnlyTheMessagesHoldingTheText_untilCleared(FxRobot robot) {
        startReading(robot);

        type(robot, "#findField", "ORDER-1");

        waitUntil(() -> list(robot).getItems().size() == MESSAGES / 2);
        assertThat(list(robot).getItems()).allMatch(event -> event.getKeyAsString().equals("order-1"));

        // Only the value of the fifth message holds a 4.
        type(robot, "#findField", "4");
        waitUntil(() -> list(robot).getItems().size() == 1);

        type(robot, "#findField", "");
        waitUntil(() -> list(robot).getItems().size() == MESSAGES);
    }

    @Test
    void selectingAMessage_showsItsDetail(FxRobot robot) {
        startReading(robot);

        robot.interact(() -> list(robot).getSelectionModel().select(3));

        waitUntil(() -> "order-1".equals(text(robot, "#keyValue")));
        assertThat(text(robot, "#offsetValue")).contains("3");
    }

    @Test
    void consume_failing_explainsItAndOffersToRetry(FxRobot robot) {
        doThrow(new KafkaException("boom")).when(consumer).processEvents(any(), any(), any(), any(), any(), any());

        press(robot, "#consumeButton");

        waitUntil(() -> isShown(robot, "#failureBanner"));
        assertThat(text(robot, "#failureText")).contains("boom");
        assertThat(robot.lookup("#consumeButton").queryAs(Button.class).getText()).isEqualTo("Retry");
    }
}
