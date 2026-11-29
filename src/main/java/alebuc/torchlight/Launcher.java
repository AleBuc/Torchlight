package alebuc.torchlight;

/**
 * Entry point of the executable jar. Started from the class path, the JVM refuses a main class that extends
 * {@code javafx.application.Application} unless JavaFX is on the module path: this plain class starts it instead.
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        JavaFXApplication.main(args);
    }
}
