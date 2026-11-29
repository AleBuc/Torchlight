package alebuc.torchlight.ui;

import alebuc.torchlight.component.JsonEditor;
import alebuc.torchlight.component.Theme;
import alebuc.torchlight.controller.ProducerController;
import alebuc.torchlight.model.DataType;
import alebuc.torchlight.model.Partition;
import alebuc.torchlight.model.Topic;
import alebuc.torchlight.producer.KafkaEventProducer;
import alebuc.torchlight.producer.SentMessage;
import javafx.scene.Scene;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.stage.Stage;
import org.apache.kafka.common.errors.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.api.FxRobot;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.Start;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;

import static alebuc.torchlight.ui.FxTestSupport.isShown;
import static alebuc.torchlight.ui.FxTestSupport.press;
import static alebuc.torchlight.ui.FxTestSupport.waitUntil;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The tab producing messages, with a producer that records what it is asked to send.
 */
@ExtendWith(ApplicationExtension.class)
class ProducerScreenTest {

    private final KafkaEventProducer producer = mock(KafkaEventProducer.class);
    private final AtomicInteger readingsOpened = new AtomicInteger();

    @Start
    void start(Stage stage) throws Exception {
        Topic topic = Topic.builder().name("orders")
                .partition(new Partition(0, 0, 10)).partition(new Partition(1, 0, 10)).build();
        ProducerController controller = new ProducerController(topic, producer, readingsOpened::incrementAndGet);
        Scene scene = new Scene(controller.getContent(), 1000, 700);
        Theme.apply(scene);
        stage.setScene(scene);
        stage.show();
    }

    private static void setType(FxRobot robot, String selector, DataType type) {
        ChoiceBox<DataType> choice = robot.lookup(selector).query();
        robot.interact(() -> choice.setValue(type));
    }

    private static void setText(FxRobot robot, String editorSelector, String text) {
        JsonEditor editor = robot.lookup(editorSelector).query();
        robot.interact(() -> editor.getTextArea().setText(text));
    }

    private static String text(FxRobot robot, String editorSelector) {
        return robot.lookup(editorSelector).<JsonEditor>query().getTextArea().getText();
    }

    @Test
    void send_stringKeyAndValue_sendsTheirBytesAndListsTheMessage(FxRobot robot) {
        when(producer.send(any(), any(), any(), any())).thenReturn(new SentMessage(1, 42, Instant.now()));
        setText(robot, "#keyEditor", "order-4");
        setText(robot, "#valueEditor", "hello");

        press(robot, "#sendButton");

        ListView<?> sent = robot.lookup("#sentListView").query();
        waitUntil(() -> sent.getItems().size() == 1);
        verify(producer).send(eq("orders"), isNull(), eq("order-4".getBytes(StandardCharsets.UTF_8)),
                eq("hello".getBytes(StandardCharsets.UTF_8)));
        assertThat(robot.lookup("#sentTitle").queryAs(Label.class).getText()).endsWith("1");
        assertThat(isShown(robot, "#errorBox")).isFalse();
    }

    @Test
    void send_chosenPartitionAndNoKey_sendsToThatPartitionWithoutKey(FxRobot robot) {
        when(producer.send(any(), any(), any(), any())).thenReturn(new SentMessage(1, 0, Instant.now()));
        ChoiceBox<Integer> partition = robot.lookup("#partitionChoice").query();
        robot.interact(() -> partition.setValue(1));
        setText(robot, "#valueEditor", "v");

        press(robot, "#sendButton");

        waitUntil(() -> !robot.lookup("#sentListView").<ListView<?>>query().getItems().isEmpty());
        verify(producer).send(eq("orders"), eq(1), isNull(), any());
    }

    @Test
    void send_invalidJsonValue_showsTheProblemWithItsLineAndSendsNothing(FxRobot robot) {
        setType(robot, "#valueTypeChoice", DataType.JSON);
        setText(robot, "#valueEditor", "{\n  \"id\": 1,,\n}");

        press(robot, "#sendButton");

        waitUntil(() -> isShown(robot, "#valueProblemLabel"));
        assertThat(robot.lookup("#valueProblemLabel").queryAs(Label.class).getText()).startsWith("Line 2, column");
        verify(producer, never()).send(any(), any(), any(), any());
    }

    @Test
    void typing_invalidJson_isReportedWithoutPressingSend_thenClearedOnceFixed(FxRobot robot) {
        setType(robot, "#keyTypeChoice", DataType.JSON);
        setText(robot, "#keyEditor", "{\"id\": }");
        waitUntil(() -> isShown(robot, "#keyProblemLabel"));

        setText(robot, "#keyEditor", "{\"id\": 1}");

        waitUntil(() -> !isShown(robot, "#keyProblemLabel"));
    }

    @Test
    void formatJson_indentsAValidDocument_andLeavesAnInvalidOneAsTyped(FxRobot robot) {
        assertThat(isShown(robot, "#formatValueButton")).as("only offered for JSON").isFalse();
        setType(robot, "#valueTypeChoice", DataType.JSON);
        assertThat(isShown(robot, "#formatValueButton")).isTrue();
        setText(robot, "#valueEditor", "{\"a\":1,\"b\":[true]}");

        press(robot, "#formatValueButton");

        assertThat(text(robot, "#valueEditor")).isEqualTo("{\n  \"a\": 1,\n  \"b\": [\n    true\n  ]\n}");

        setText(robot, "#valueEditor", "{\"a\":");
        press(robot, "#formatValueButton");

        assertThat(text(robot, "#valueEditor")).isEqualTo("{\"a\":");
        assertThat(isShown(robot, "#valueProblemLabel")).isTrue();
    }

    @Test
    void send_keyNotOfItsType_saysSoAndSendsNothing(FxRobot robot) {
        setType(robot, "#keyTypeChoice", DataType.INTEGER);
        setText(robot, "#keyEditor", "abc");
        setText(robot, "#valueEditor", "v");

        press(robot, "#sendButton");

        assertThat(robot.lookup("#errorLabel").queryAs(Label.class).getText()).startsWith("Key:").contains("abc");
        verify(producer, never()).send(any(), any(), any(), any());
    }

    @Test
    void send_tombstone_needsAKey_thenSendsTheKeyAlone(FxRobot robot) {
        when(producer.send(any(), any(), any(), any())).thenReturn(new SentMessage(0, 7, Instant.now()));
        CheckBox tombstone = robot.lookup("#tombstoneCheckBox").query();
        robot.interact(() -> tombstone.setSelected(true));

        press(robot, "#sendButton");
        assertThat(robot.lookup("#errorLabel").queryAs(Label.class).getText()).contains("tombstone needs a key");

        setText(robot, "#keyEditor", "order-4");
        press(robot, "#sendButton");

        waitUntil(() -> !robot.lookup("#sentListView").<ListView<?>>query().getItems().isEmpty());
        verify(producer).send(eq("orders"), isNull(), any(), isNull());
    }

    @Test
    void send_refusedByTheCluster_explainsItAndKeepsTheMessage(FxRobot robot) {
        when(producer.send(any(), any(), any(), any())).thenThrow(new TimeoutException("Expiring 1 record(s)"));
        setText(robot, "#valueEditor", "v");

        press(robot, "#sendButton");

        waitUntil(() -> isShown(robot, "#errorBox"));
        assertThat(robot.lookup("#errorLabel").queryAs(Label.class).getText()).contains("may not have been written");
        assertThat(isShown(robot, "#errorDetailsLink")).isTrue();
        assertThat(text(robot, "#valueEditor")).isEqualTo("v");
        assertThat(robot.lookup("#sentListView").<ListView<?>>query().getItems()).isEmpty();
    }

    @Test
    void readThisTopic_opensTheReading(FxRobot robot) {
        press(robot, "Read this topic");

        assertThat(readingsOpened).hasValue(1);
    }
}
