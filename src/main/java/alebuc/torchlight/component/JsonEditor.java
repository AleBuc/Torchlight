package alebuc.torchlight.component;

import alebuc.torchlight.utils.ValueUtils;
import alebuc.torchlight.utils.ValueUtils.JsonProblem;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Rectangle2D;
import javafx.scene.control.TextArea;
import javafx.scene.control.skin.TextAreaSkin;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Polyline;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;
import org.apache.commons.lang3.StringUtils;

/**
 * A text area for a key or a value, on several lines. While {@link #jsonProperty() JSON} is on, the text is
 * checked shortly after each change: the first problem is published by {@link #problemProperty()} and its line
 * is underlined with a red wave. An empty text is not a problem to underline: there is nothing to point at.
 */
public class JsonEditor extends StackPane {

    /** Half the length of a wave of the underline, and its height. */
    private static final double WAVE = 2.5;
    /** The check waits for a pause in the typing, not to flicker on every character. */
    private static final Duration TYPING_PAUSE = Duration.millis(250);

    private final TextArea textArea = new TextArea();
    private final Polyline underline = new Polyline();
    private final Pane overlay = new Pane(underline);
    private final BooleanProperty json = new SimpleBooleanProperty(this, "json", false);
    private final ReadOnlyObjectWrapper<JsonProblem> problem = new ReadOnlyObjectWrapper<>(this, "problem");
    private final PauseTransition check = new PauseTransition(TYPING_PAUSE);

    public JsonEditor() {
        getStyleClass().add("json-editor");
        textArea.getStyleClass().add("message-value");
        underline.getStyleClass().add("lint-underline");
        underline.setManaged(false);
        overlay.setMouseTransparent(true);
        // The underline scrolls with the text, and never leaves the text area.
        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(overlay.widthProperty().subtract(2.0));
        clip.heightProperty().bind(overlay.heightProperty().subtract(2.0));
        clip.setX(1.0);
        clip.setY(1.0);
        overlay.setClip(clip);
        getChildren().addAll(textArea, overlay);

        check.setOnFinished(_ -> lint());
        textArea.textProperty().addListener(_ -> {
            // The underline no longer matches a text that changed: it comes back with the next check.
            underline.setVisible(false);
            check.playFromStart();
        });
        json.addListener(_ -> lint());
        textArea.disabledProperty().addListener(_ -> lint());
        textArea.scrollTopProperty().addListener(_ -> drawUnderline());
        textArea.scrollLeftProperty().addListener(_ -> drawUnderline());
        textArea.widthProperty().addListener(_ -> drawUnderline());
        textArea.heightProperty().addListener(_ -> drawUnderline());
        textArea.skinProperty().addListener(_ -> Platform.runLater(this::drawUnderline));
        problem.addListener(_ -> Platform.runLater(this::drawUnderline));
        underline.setVisible(false);
    }

    /**
     * @return the text area, to read and set the text, the prompt and the focus
     */
    public TextArea getTextArea() {
        return textArea;
    }

    /**
     * Whether the text is a JSON document, to check and underline.
     */
    public BooleanProperty jsonProperty() {
        return json;
    }

    public boolean isJson() {
        return json.get();
    }

    public void setJson(boolean json) {
        this.json.set(json);
    }

    /**
     * The first problem of the JSON document, {@code null} if it is valid, empty, or not JSON.
     */
    public ReadOnlyObjectProperty<JsonProblem> problemProperty() {
        return problem.getReadOnlyProperty();
    }

    public int getPrefRowCount() {
        return textArea.getPrefRowCount();
    }

    public void setPrefRowCount(int rows) {
        textArea.setPrefRowCount(rows);
    }

    public String getPromptText() {
        return textArea.getPromptText();
    }

    public void setPromptText(String prompt) {
        textArea.setPromptText(prompt);
    }

    /**
     * Checks the text now, without waiting for a pause in the typing.
     *
     * @return the first problem, {@code null} if there is none
     */
    public JsonProblem lint() {
        check.stop();
        String text = textArea.getText();
        boolean checked = json.get() && !textArea.isDisabled() && StringUtils.isNotBlank(text);
        problem.set(checked ? ValueUtils.jsonProblem(text) : null);
        drawUnderline();
        return problem.get();
    }

    /**
     * Indents the JSON document. Does nothing if it is not valid: {@link #problemProperty()} says why.
     *
     * @return {@code true} if the text was indented
     */
    public boolean format() {
        if (lint() != null || StringUtils.isBlank(textArea.getText())) {
            return false;
        }
        String pretty = ValueUtils.prettyJson(textArea.getText());
        if (!pretty.equals(textArea.getText())) {
            textArea.setText(pretty);
            lint();
        }
        return true;
    }

    /**
     * Draws a wave under the line of the problem, from its first to its last character.
     */
    private void drawUnderline() {
        JsonProblem current = problem.get();
        if (current == null || !(textArea.getSkin() instanceof TextAreaSkin skin)) {
            underline.setVisible(false);
            return;
        }
        String text = StringUtils.defaultString(textArea.getText());
        int start = 0;
        for (int line = 1; line < current.line(); line++) {
            int next = text.indexOf('\n', start);
            if (next < 0) {
                break;
            }
            start = next + 1;
        }
        int end = text.indexOf('\n', start);
        end = end < 0 ? text.length() : end;
        // The indentation is not underlined.
        while (start < end && Character.isWhitespace(text.charAt(start))) {
            start++;
        }
        if (text.isEmpty()) {
            underline.setVisible(false);
            return;
        }
        try {
            Rectangle2D first = skin.getCharacterBounds(Math.min(start, text.length() - 1));
            double fromX;
            double toX;
            double y;
            if (end > start) {
                Rectangle2D last = skin.getCharacterBounds(end - 1);
                fromX = first.getMinX();
                toX = last.getMaxX();
                y = first.getMaxY();
            } else if (start >= text.length()) {
                // An empty last line: under the place of its first character, one line below the previous one.
                fromX = textArea.snappedLeftInset() + 8.0;
                toX = fromX + 24.0;
                y = first.getMaxY() + first.getHeight();
            } else {
                // An empty line: only its line break has bounds.
                fromX = first.getMinX();
                toX = fromX + 24.0;
                y = first.getMaxY();
            }
            underline.getPoints().clear();
            boolean up = false;
            for (double x = fromX; x <= Math.max(toX, fromX + 3 * WAVE); x += WAVE) {
                underline.getPoints().addAll(x, y + (up ? 0.0 : WAVE));
                up = !up;
            }
            underline.setVisible(true);
        } catch (RuntimeException e) {
            // The skin has not laid the text out yet: the next layout draws it.
            underline.setVisible(false);
        }
    }
}
