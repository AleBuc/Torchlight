package alebuc.torchlight.controller;

import alebuc.torchlight.component.Dialogs;
import alebuc.torchlight.component.Icons;
import alebuc.torchlight.component.JsonEditor;
import alebuc.torchlight.model.DataType;
import alebuc.torchlight.model.Topic;
import alebuc.torchlight.producer.KafkaEventProducer;
import alebuc.torchlight.producer.SentMessage;
import alebuc.torchlight.utils.ErrorMessages;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextArea;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.io.IOException;
import java.text.NumberFormat;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * A tab writing messages to one topic: a key, a value and the partition they go to, then the list of the
 * messages sent from the tab, each with the partition and offset the cluster gave it.
 */
@Slf4j
public class ProducerController {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    /** The choice leaving the partition to Kafka. */
    private static final int ANY_PARTITION = -1;

    private final KafkaEventProducer producer;
    private final String topic;
    /** Opens the reading of the topic. */
    private final Runnable onOpenReading;
    private final ObservableList<Sent> sentMessages = FXCollections.observableArrayList();
    /** Why the last send failed, for the technical details; {@code null} if the message was only invalid. */
    private ErrorMessages.Message failure;

    @Getter
    private final Parent content;

    @FXML
    private Label topicName;
    @FXML
    private Label topicSummary;
    @FXML
    private ChoiceBox<DataType> keyTypeChoice;
    @FXML
    private JsonEditor keyEditor;
    @FXML
    private Label keyProblemLabel;
    @FXML
    private Button formatKeyButton;
    @FXML
    private ChoiceBox<Integer> partitionChoice;
    @FXML
    private ChoiceBox<DataType> valueTypeChoice;
    @FXML
    private CheckBox tombstoneCheckBox;
    @FXML
    private JsonEditor valueEditor;
    @FXML
    private Label valueProblemLabel;
    @FXML
    private Button formatValueButton;
    @FXML
    private HBox errorBox;
    @FXML
    private Label errorLabel;
    @FXML
    private Hyperlink errorDetailsLink;
    @FXML
    private Label sendingLabel;
    @FXML
    private Button sendButton;
    @FXML
    private Label sentTitle;
    @FXML
    private ListView<Sent> sentListView;

    /**
     * A message sent from the tab.
     *
     * @param key   the key as typed, {@code null} without key
     * @param value the value as typed, {@code null} for a tombstone
     * @param where where the cluster wrote it
     */
    private record Sent(String key, String value, SentMessage where) {
    }

    public ProducerController(Topic topic, KafkaEventProducer producer, Runnable onOpenReading) throws IOException {
        this.producer = producer;
        this.topic = topic.getName();
        this.onOpenReading = onOpenReading;
        FXMLLoader loader = new FXMLLoader(getClass().getClassLoader().getResource("producer.fxml"));
        loader.setController(this);
        content = loader.load();
        init(topic);
    }

    private void init(Topic topic) {
        topicName.setText(topic.getName());
        int partitions = topic.getPartitionsCount();
        topicSummary.setText("Send messages to this topic · %d partition%s".formatted(partitions, partitions == 1 ? "" : "s"));
        for (ChoiceBox<DataType> choice : java.util.List.of(keyTypeChoice, valueTypeChoice)) {
            choice.getItems().setAll(DataType.values());
            choice.setConverter(DataType.getStringConverter());
            choice.setValue(DataType.DEFAULT);
        }
        partitionChoice.getItems().add(ANY_PARTITION);
        for (int partition = 0; partition < partitions; partition++) {
            partitionChoice.getItems().add(partition);
        }
        partitionChoice.setConverter(new StringConverter<>() {
            @Override
            public String toString(Integer partition) {
                return partition == null || partition == ANY_PARTITION ? "Chosen by Kafka" : "Partition " + partition;
            }

            @Override
            public Integer fromString(String text) {
                return null;
            }
        });
        partitionChoice.setValue(ANY_PARTITION);
        valueEditor.getTextArea().disableProperty().bind(tombstoneCheckBox.selectedProperty());
        valueTypeChoice.disableProperty().bind(tombstoneCheckBox.selectedProperty());
        keyEditor.getTextArea().setAccessibleText("Key");
        valueEditor.getTextArea().setAccessibleText("Value");
        initJson(keyEditor, keyTypeChoice, keyProblemLabel, formatKeyButton);
        initJson(valueEditor, valueTypeChoice, valueProblemLabel, formatValueButton);
        formatValueButton.disableProperty().bind(tombstoneCheckBox.selectedProperty());
        sendButton.setGraphic(Icons.SEND.create(12));

        Label nothingSent = new Label("Nothing sent yet. Each message sent is listed here, with its partition and offset.");
        nothingSent.getStyleClass().add("muted");
        nothingSent.setWrapText(true);
        sentListView.setPlaceholder(nothingSent);
        sentListView.setItems(sentMessages);
        sentListView.setCellFactory(_ -> new SentCell());

        // Ctrl+Enter sends from any field, the value included, where Enter alone adds a line.
        content.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER && event.isShortcutDown() && !sendButton.isDisabled()) {
                send();
                event.consume();
            }
        });
        // A message being corrected is no longer the one the error is about.
        keyEditor.getTextArea().textProperty().addListener(_ -> showError(null, null));
        valueEditor.getTextArea().textProperty().addListener(_ -> showError(null, null));
        keyTypeChoice.valueProperty().addListener(_ -> showError(null, null));
        valueTypeChoice.valueProperty().addListener(_ -> showError(null, null));
        tombstoneCheckBox.selectedProperty().addListener(_ -> showError(null, null));
    }

    /**
     * Checks an editor as JSON while its type is JSON: the problem is said under it, and "Format JSON" is shown.
     */
    private static void initJson(JsonEditor editor, ChoiceBox<DataType> type, Label problemLabel, Button format) {
        editor.jsonProperty().bind(type.valueProperty().isEqualTo(DataType.JSON));
        format.visibleProperty().bind(editor.jsonProperty());
        format.managedProperty().bind(format.visibleProperty());
        editor.problemProperty().addListener((_, _, problem) -> {
            problemLabel.setText(problem == null ? null : problem.describe());
            problemLabel.setVisible(problem != null);
            problemLabel.setManaged(problem != null);
        });
    }

    @FXML
    void formatKey() {
        format(keyEditor);
    }

    @FXML
    void formatValue() {
        format(valueEditor);
    }

    /**
     * Indents the JSON of an editor. An invalid document is left as typed: its problem is shown under it.
     */
    private static void format(JsonEditor editor) {
        editor.format();
        editor.getTextArea().requestFocus();
    }

    /**
     * Puts the cursor in the value, where a message starts.
     */
    public void focusValue() {
        valueEditor.getTextArea().requestFocus();
    }

    @FXML
    void openReading() {
        onOpenReading.run();
    }

    @FXML
    void showFailureDetails() {
        if (failure != null) {
            Dialogs.showTechnicalDetails(content.getScene() == null ? null : content.getScene().getWindow(), failure.details());
        }
    }

    /**
     * Checks the message, then sends it on a background thread, since it waits for the cluster.
     */
    @FXML
    void send() {
        TextArea keyArea = keyEditor.getTextArea();
        TextArea valueArea = valueEditor.getTextArea();
        String keyText = StringUtils.isEmpty(keyArea.getText()) ? null : keyArea.getText();
        String valueText = tombstoneCheckBox.isSelected() ? null : StringUtils.defaultString(valueArea.getText());
        // The problem of a JSON document is already said under its editor, with its line underlined.
        if (keyEditor.lint() != null) {
            keyArea.requestFocus();
            return;
        }
        if (valueEditor.lint() != null) {
            valueArea.requestFocus();
            return;
        }
        byte[] key;
        byte[] value;
        try {
            key = keyTypeChoice.getValue().encode(keyText);
        } catch (IllegalArgumentException e) {
            showError("Key: " + e.getMessage(), null);
            keyArea.requestFocus();
            return;
        }
        if (valueText != null && valueText.isBlank() && valueTypeChoice.getValue() != DataType.STRING) {
            showError("Type a value, or check \u201cNo value (tombstone)\u201d.", null);
            valueArea.requestFocus();
            return;
        }
        if (valueText == null && key == null) {
            showError("A tombstone needs a key: it tells which messages to delete.", null);
            keyArea.requestFocus();
            return;
        }
        try {
            value = valueTypeChoice.getValue().encode(valueText);
        } catch (IllegalArgumentException e) {
            showError("Value: " + e.getMessage(), null);
            valueArea.requestFocus();
            return;
        }
        Integer partition = partitionChoice.getValue() == ANY_PARTITION ? null : partitionChoice.getValue();
        Task<SentMessage> sending = new Task<>() {
            @Override
            protected SentMessage call() {
                return producer.send(topic, partition, key, value);
            }
        };
        sending.setOnSucceeded(_ -> {
            setSending(false);
            sentMessages.addFirst(new Sent(keyText, valueText, sending.getValue()));
            sentTitle.setText("Sent from this tab · " + NumberFormat.getIntegerInstance().format(sentMessages.size()));
            sentListView.scrollTo(0);
        });
        sending.setOnFailed(_ -> {
            setSending(false);
            ErrorMessages.Message message = ErrorMessages.producing(sending.getException());
            showError(message.summary(), message);
        });
        showError(null, null);
        setSending(true);
        Thread.ofPlatform().name("torchlight-producer").daemon().start(sending);
    }

    private void setSending(boolean sending) {
        sendButton.setDisable(sending);
        sendingLabel.setVisible(sending);
        sendingLabel.setManaged(sending);
    }

    /**
     * @param text    what is wrong, {@code null} to clear it
     * @param failure the failure of the cluster behind it, {@code null} if the message itself is not valid
     */
    private void showError(String text, ErrorMessages.Message failure) {
        this.failure = failure;
        errorLabel.setText(text);
        errorBox.setVisible(text != null);
        errorBox.setManaged(text != null);
        errorDetailsLink.setVisible(failure != null);
        errorDetailsLink.setManaged(failure != null);
    }

    /**
     * A sent message: where and when it was written, then its key and the start of its value.
     */
    private static final class SentCell extends ListCell<Sent> {
        private final Label where = new Label();
        private final Label key = new Label();
        private final Label value = new Label();
        private final VBox box = new VBox(2.0, new HBox(10.0, where, key), value);

        SentCell() {
            getStyleClass().add("event-cell");
            where.getStyleClass().add("muted");
            where.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
            key.getStyleClass().add("event-key");
            value.getStyleClass().add("event-value");
            key.setMinWidth(0.0);
            value.setMinWidth(0.0);
            box.setMinWidth(0.0);
            setPrefWidth(0.0);
        }

        @Override
        protected void updateItem(Sent sent, boolean empty) {
            super.updateItem(sent, empty);
            if (empty || sent == null) {
                setGraphic(null);
                return;
            }
            where.setText("%s · partition %d · offset %s".formatted(TIME.format(sent.where().timestamp()),
                    sent.where().partition(), NumberFormat.getIntegerInstance().format(sent.where().offset())));
            key.setText(sent.key() == null ? "No key" : StringUtils.abbreviate(sent.key().replaceAll("\\s+", " "), 120));
            key.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("no-key"), sent.key() == null);
            value.setText(sent.value() == null ? "No value (tombstone)" : StringUtils.abbreviate(sent.value().replaceAll("\\s+", " "), 300));
            setGraphic(box);
        }
    }
}
