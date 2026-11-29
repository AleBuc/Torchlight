package alebuc.torchlight.component;

import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.TextArea;
import javafx.scene.layout.Region;
import javafx.stage.Window;

/**
 * Dialogs shared by the screens.
 */
public final class Dialogs {

    private Dialogs() {
    }

    /**
     * Shows the technical message of a failure, which the screens keep out of their plain-word explanation.
     *
     * @param owner   the window the dialog belongs to, {@code null} if unknown
     * @param details the technical message
     */
    public static void showTechnicalDetails(Window owner, String details) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION, null, ButtonType.CLOSE);
        alert.setTitle("Torchlight");
        alert.setHeaderText("Technical details");
        TextArea text = new TextArea(details);
        text.setEditable(false);
        text.setWrapText(true);
        text.setPrefRowCount(8);
        alert.getDialogPane().setContent(text);
        Theme.apply(alert);
        alert.getDialogPane().setMinHeight(Region.USE_PREF_SIZE);
        if (owner != null) {
            alert.initOwner(owner);
        }
        alert.show();
    }
}
