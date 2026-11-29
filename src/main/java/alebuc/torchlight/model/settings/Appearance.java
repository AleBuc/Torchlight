package alebuc.torchlight.model.settings;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;

/**
 * The color theme of the windows.
 */
public enum Appearance {
    /** Light or dark, like the color scheme of the system. */
    @JsonEnumDefaultValue
    SYSTEM("Same as the system"),
    LIGHT("Light"),
    DARK("Dark");

    private final String label;

    Appearance(String label) {
        this.label = label;
    }

    /**
     * @return the name shown in the settings
     */
    public String label() {
        return label;
    }
}
