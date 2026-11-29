package alebuc.torchlight.model.settings;

/**
 * The settings of the application, kept from one run to the next.
 *
 * @param appearance the color theme of the windows; a missing value follows the system
 */
public record Settings(Appearance appearance) {

    public static final Settings DEFAULT = new Settings(Appearance.SYSTEM);

    public Settings {
        if (appearance == null) {
            appearance = Appearance.SYSTEM;
        }
    }
}
