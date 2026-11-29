package alebuc.torchlight.ui;

import javafx.scene.Node;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.TextInputControl;
import org.testfx.api.FxRobot;
import org.testfx.util.WaitForAsyncUtils;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;

/**
 * Helpers of the screen tests. The screens are driven through their controls, found by the {@code fx:id} of the
 * FXML files, on the JavaFX thread.
 */
final class FxTestSupport {

    private FxTestSupport() {
    }

    /**
     * Waits until a condition holds, for instance after a background task of a screen.
     */
    static void waitUntil(BooleanSupplier condition) {
        try {
            WaitForAsyncUtils.waitFor(15, TimeUnit.SECONDS, condition::getAsBoolean);
        } catch (TimeoutException e) {
            throw new AssertionError("The expected state was not reached in time", e);
        }
        WaitForAsyncUtils.waitForFxEvents();
    }

    /**
     * Presses a button, as a click or the keyboard would.
     */
    static void press(FxRobot robot, String selector) {
        ButtonBase button = robot.lookup(selector).queryAs(ButtonBase.class);
        robot.interact(button::fire);
    }

    /**
     * Replaces the text of a field.
     */
    static void type(FxRobot robot, String selector, String text) {
        TextInputControl field = robot.lookup(selector).queryAs(TextInputControl.class);
        robot.interact(() -> field.setText(text));
    }

    static boolean isShown(FxRobot robot, String selector) {
        Node node = robot.lookup(selector).query();
        return node.isVisible() && node.isManaged();
    }
}
