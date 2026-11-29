package alebuc.torchlight.component;

import alebuc.torchlight.model.Event;
import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.OverrunStyle;
import javafx.scene.layout.VBox;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Shows a message on two lines: its timestamp, partition, offset and key, then a preview of its value,
 * truncated to the width of the list so that it never needs a horizontal scroll bar.
 */
public class EventListCell extends ListCell<Event> {

    private static final DateTimeFormatter TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS").withZone(ZoneId.systemDefault());

    private final Label header = new Label();
    private final Label valuePreview = new Label();
    private final VBox content = new VBox(2.0, header, valuePreview);

    public EventListCell() {
        getStyleClass().add("event-cell");
        header.getStyleClass().add("event-header");
        valuePreview.getStyleClass().add("event-value");
        header.setTextOverrun(OverrunStyle.ELLIPSIS);
        valuePreview.setTextOverrun(OverrunStyle.ELLIPSIS);
        content.setPadding(new Insets(2.0, 0.0, 2.0, 0.0));
        // The cell takes the width of the list, so the labels are truncated instead of scrolling.
        content.setMinWidth(0.0);
        content.setPrefWidth(1.0);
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
        header.setText("%s  ·  partition %d  ·  offset %d  ·  key %s".formatted(
                TIMESTAMP_FORMAT.format(event.getTimestamp()), event.getPartition(), event.getOffset(),
                event.getKeyPreview()));
        valuePreview.setText(event.getValuePreview());
        setGraphic(content);
    }
}
