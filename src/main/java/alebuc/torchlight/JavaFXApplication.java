package alebuc.torchlight;

import alebuc.torchlight.component.SettingsWindow;
import alebuc.torchlight.component.Theme;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;

/**
 * JavaFX App
 */
public class JavaFXApplication extends Application {

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) throws IOException {
        SettingsWindow.applySavedSettings();
        FXMLLoader loader = new FXMLLoader(getClass().getClassLoader().getResource("login.fxml"));
        Parent root = loader.load();
        Scene scene = new Scene(root);
        stage.setTitle("Torchlight");
        stage.setScene(scene);
        Theme.apply(stage);
        stage.show();
    }

    @Override
    public void stop() {
        Platform.exit();
    }
}