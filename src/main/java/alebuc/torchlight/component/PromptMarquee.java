package alebuc.torchlight.component;

import javafx.animation.Animation;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.TextInputControl;
import javafx.scene.text.Text;
import javafx.util.Duration;

/**
 * Scrolls the prompt text of a field that is too narrow to show it whole: the text slides to its end, waits,
 * then slides back. A prompt that fits, or a field holding a value, is left alone. Nothing moves when the system
 * asks for reduced motion.
 */
public final class PromptMarquee {

    /** Time the text stays still at each end. */
    private static final Duration REST = Duration.seconds(1.5);
    /** Scrolling speed, in pixels per second: slow enough to read along. */
    private static final double SPEED = 30.0;

    private final TextInputControl field;
    private Timeline timeline;
    private Text scrolled;

    private PromptMarquee(TextInputControl field) {
        this.field = field;
    }

    /**
     * Makes the prompt text of the field scroll whenever it is cropped.
     */
    public static void install(TextInputControl field) {
        PromptMarquee marquee = new PromptMarquee(field);
        field.widthProperty().addListener(_ -> marquee.refreshLater());
        field.textProperty().addListener(_ -> marquee.refreshLater());
        field.promptTextProperty().addListener(_ -> marquee.refreshLater());
        field.skinProperty().addListener(_ -> marquee.refreshLater());
        field.sceneProperty().addListener(_ -> marquee.refreshLater());
        field.disabledProperty().addListener(_ -> marquee.refreshLater());
        Platform.getPreferences().reducedMotionProperty().addListener(_ -> marquee.refreshLater());
        marquee.refreshLater();
    }

    /** The skin creates and lays out the prompt after the change that calls for it. */
    private void refreshLater() {
        Platform.runLater(this::refresh);
    }

    private void refresh() {
        stop();
        String prompt = field.getPromptText();
        boolean promptShown = field.getScene() != null && prompt != null && !prompt.isEmpty()
                && (field.getText() == null || field.getText().isEmpty());
        if (!promptShown || Platform.getPreferences().isReducedMotion()) {
            return;
        }
        Text promptNode = findPrompt(field, prompt);
        if (promptNode == null) {
            return;
        }
        double room = field.getWidth() - field.snappedLeftInset() - field.snappedRightInset();
        double overflow = promptNode.getLayoutBounds().getWidth() - room;
        if (room <= 0 || overflow <= 1) {
            return;
        }
        Duration scroll = Duration.seconds(overflow / SPEED);
        scrolled = promptNode;
        timeline = new Timeline(
                new KeyFrame(Duration.ZERO, new KeyValue(promptNode.translateXProperty(), 0.0)),
                new KeyFrame(REST, new KeyValue(promptNode.translateXProperty(), 0.0)),
                new KeyFrame(REST.add(scroll),
                        new KeyValue(promptNode.translateXProperty(), -overflow, Interpolator.EASE_BOTH)),
                new KeyFrame(REST.add(scroll).add(REST), new KeyValue(promptNode.translateXProperty(), -overflow)));
        timeline.setAutoReverse(true);
        timeline.setCycleCount(Animation.INDEFINITE);
        timeline.play();
    }

    private void stop() {
        if (timeline != null) {
            timeline.stop();
            timeline = null;
        }
        if (scrolled != null) {
            scrolled.setTranslateX(0.0);
            scrolled = null;
        }
    }

    /** The prompt is the text node of the skin that shows the prompt text. */
    private static Text findPrompt(Node node, String prompt) {
        if (node instanceof Text text && prompt.equals(text.getText())) {
            return text;
        }
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                Text found = findPrompt(child, prompt);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
