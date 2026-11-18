package alebuc.torchlight.controller;

import alebuc.torchlight.model.Event;
import alebuc.torchlight.utils.ValueUtils;
import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.Headers;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Shows one message: its metadata, its key on one line, and its value on the whole height.
 */
public class EventDetailController {

    private static final DateTimeFormatter TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS xxx").withZone(ZoneId.systemDefault());

    @FXML
    private Label metadataLabel;
    @FXML
    private TextField keyTextField;
    @FXML
    private Label valueTypeLabel;
    @FXML
    private TextArea valueTextField;
    @FXML
    private TextArea headersTextField;
    @FXML
    private CheckBox headersAsHexCheckBox;

    private Event event;

    @FXML
    public void initialize() {
        headersAsHexCheckBox.selectedProperty().addListener((_, _, hex) -> {
            if (event != null) {
                headersTextField.setText(headersAsString(event.getHeaders(), hex));
            }
        });
    }

    /**
     * Shows a message, in place of the previous one.
     */
    public void showEvent(Event event) {
        this.event = event;
        metadataLabel.setText("%s  ·  partition %d  ·  offset %d  ·  %s".formatted(event.getTopic(),
                event.getPartition(), event.getOffset(), TIMESTAMP_FORMAT.format(event.getTimestamp())));
        // A key is meant to be short: it is shown on one line.
        keyTextField.setText(event.getKeyPreview());
        valueTypeLabel.setText(event.getValueType().getName());
        valueTextField.setText(event.getValueAsString());
        headersTextField.setText(headersAsString(event.getHeaders(), headersAsHexCheckBox.isSelected()));
    }

    /**
     * Moves the keyboard focus to the value, to scroll or select it.
     */
    public void focusValue() {
        valueTextField.requestFocus();
    }

    @FXML
    void copyKey() {
        copy(event.getKeyAsString());
    }

    @FXML
    void copyValue() {
        copy(event.getValueAsString());
    }

    private static void copy(String text) {
        ClipboardContent content = new ClipboardContent();
        content.putString(text);
        Clipboard.getSystemClipboard().setContent(content);
    }

    private static String headersAsString(Headers headers, boolean hex) {
        StringBuilder sb = new StringBuilder();
        for (Header header : headers) {
            sb.append(header.key()).append(": ").append(ValueUtils.bytesToDisplay(header.value(), hex)).append("\n");
        }
        return sb.toString();
    }
}
