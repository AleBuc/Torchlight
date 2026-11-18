package alebuc.torchlight.controller;

import alebuc.torchlight.component.Icons;
import alebuc.torchlight.model.Event;
import alebuc.torchlight.utils.ValueUtils;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TextArea;
import javafx.scene.control.Tooltip;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import lombok.Setter;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.Headers;

import java.text.NumberFormat;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Shows one message: a title, its metadata, then its value on the whole height and its headers.
 */
public class EventDetailController {

    private static final DateTimeFormatter TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS xxx").withZone(ZoneId.systemDefault());

    @FXML
    private Label titleLabel;
    @FXML
    private Button closeButton;
    @FXML
    private Label timestampValue;
    @FXML
    private Label partitionValue;
    @FXML
    private Label offsetValue;
    @FXML
    private Label keyValue;
    @FXML
    private Tab headersTab;
    @FXML
    private Label valueTypeLabel;
    @FXML
    private TextArea valueTextField;
    @FXML
    private TextArea headersTextField;
    @FXML
    private CheckBox headersAsHexCheckBox;
    @FXML
    private Button copyValueButton;

    /**
     * Called when the user closes the detail.
     */
    @Setter
    private Runnable onClose = () -> {
    };

    private Event event;

    @FXML
    public void initialize() {
        closeButton.setGraphic(Icons.CLOSE.create(14));
        closeButton.setTooltip(new Tooltip("Close the detail (Esc)"));
        closeButton.setAccessibleText("Close the detail");
        copyValueButton.setGraphic(Icons.COPY.create(14));
        // Long values wrap instead of scrolling sideways.
        valueTextField.setWrapText(true);
        headersTextField.setWrapText(true);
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
        NumberFormat numbers = NumberFormat.getIntegerInstance();
        boolean withKey = event.getKey() != null || event.getKeyError() != null;
        titleLabel.setText(withKey
                ? "Message " + event.getKeyPreview()
                : "Message at offset " + numbers.format(event.getOffset()));
        timestampValue.setText(TIMESTAMP_FORMAT.format(event.getTimestamp()));
        partitionValue.setText(String.valueOf(event.getPartition()));
        offsetValue.setText(numbers.format(event.getOffset()));
        keyValue.setText(event.getKeyPreview());
        valueTypeLabel.setText(event.getValueType().getName());
        valueTextField.setText(event.getValueAsString());
        int headerCount = event.getHeaders().toArray().length;
        headersTab.setText("Headers (%d)".formatted(headerCount));
        headersTextField.setText(headersAsString(event.getHeaders(), headersAsHexCheckBox.isSelected()));
    }

    /**
     * Moves the keyboard focus to the value, to scroll or select it.
     */
    public void focusValue() {
        valueTextField.requestFocus();
    }

    @FXML
    void close() {
        onClose.run();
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
