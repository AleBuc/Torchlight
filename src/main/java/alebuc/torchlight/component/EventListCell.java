package alebuc.torchlight.component;

import alebuc.torchlight.model.Event;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.OverrunStyle;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.text.NumberFormat;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Shows a message on two lines: its timestamp, partition, offset and key, then a preview of its value,
 * truncated to the width of the list so that it never needs a horizontal scroll bar.
 */
public class EventListCell extends ListCell<Event> {

    private static final PseudoClass NO_KEY = PseudoClass.getPseudoClass("no-key");

    private static final DateTimeFormatter TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS xxx").withZone(ZoneId.systemDefault());

    private final NumberFormat numbers = NumberFormat.getIntegerInstance();
    private final Label timestamp = new Label();
    private final Label partition = new Label();
    private final Label offset = new Label();
    private final Label key = new Label();
    private final HBox header = new HBox(8.0, timestamp, partition, offset, key);
    private final Label valuePreview = new Label();
    private final VBox content = new VBox(4.0, header, valuePreview);

    public EventListCell() {
        getStyleClass().add("event-cell");
        timestamp.getStyleClass().add("event-meta");
        partition.getStyleClass().add("partition-chip");
        offset.getStyleClass().add("event-meta");
        key.getStyleClass().add("event-key");
        valuePreview.getStyleClass().add("event-value");
        header.setAlignment(Pos.CENTER_LEFT);
        key.setMinWidth(0.0);
        key.setTextOverrun(OverrunStyle.ELLIPSIS);
        valuePreview.setTextOverrun(OverrunStyle.ELLIPSIS);
        content.setPadding(new Insets(6.0, 4.0, 6.0, 4.0));
        // The cell takes the width of the list, so the labels are truncated instead of scrolling.
        content.setMinWidth(0.0);
        content.setPrefWidth(1.0);
        header.setMinWidth(0.0);
        setPrefWidth(0.0);
    }

    @Override
    protected void updateItem(Event event, boolean empty) {
        super.updateItem(event, empty);
        setText(null);
        if (empty || event == null) {
            setGraphic(null);
            return;
        }
        timestamp.setText(TIMESTAMP_FORMAT.format(event.getTimestamp()));
        partition.setText("P" + event.getPartition());
        offset.setText("offset " + numbers.format(event.getOffset()));
        key.setText(event.getKeyPreview());
        // A message without key is common: said quietly, so that it does not look like a key named "null".
        key.pseudoClassStateChanged(NO_KEY, event.getKey() == null && event.getKeyError() == null);
        valuePreview.setText(event.getValuePreview());
        setGraphic(content);
    }
}
