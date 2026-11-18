package alebuc.torchlight.controller;

import alebuc.torchlight.model.Event;
import alebuc.torchlight.utils.ValueUtils;
import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.Headers;

@RequiredArgsConstructor
public class EventDetailController extends TabPane {

    @FXML
    private TextArea keyTextField;
    @FXML
    private TextArea valueTextField;
    @FXML
    private TextArea headersTextField;
    @FXML
    private CheckBox headersAsHexCheckBox;

    public void setTextFields(Event<?,?> event) {
        this.keyTextField.setText(ValueUtils.stringOf(event.getKey()));
        this.keyTextField.setEditable(false);
        this.valueTextField.setText(ValueUtils.stringOf(event.getValue()));
        this.valueTextField.setEditable(false);
        this.headersTextField.setText(headersAsString(event.getHeaders(), false));
        this.headersTextField.setEditable(false);
        this.headersAsHexCheckBox.selectedProperty().addListener((_, _, hex) ->
                headersTextField.setText(headersAsString(event.getHeaders(), hex)));
    }

    private static String headersAsString(Headers headers, boolean hex) {
        StringBuilder sb = new StringBuilder();
        for (Header header : headers) {
            sb.append(header.key()).append(": ").append(ValueUtils.bytesToDisplay(header.value(), hex)).append("\n");
        }
        return sb.toString();
    }
}
