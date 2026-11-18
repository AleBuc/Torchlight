package alebuc.torchlight.model.consumer;

import javafx.util.StringConverter;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.function.Function;

/**
 * An enumeration representing choices for determining the start point of an event or process.
 * Each choice is associated with a name, a flag indicating whether a date picker should be displayed,
 * and a function to calculate the starting {@link Instant} based on the selected choice.
 * <p>
 * Enum Values:
 * - NOW: Represents the current instant. Does not show a date picker.
 * - TODAY: Represents the start of the current day, in the zone of the clock. Does not show a date picker.
 * - YESTERDAY: Represents the start of the previous day, in the zone of the clock. Does not show a date picker.
 * - SPECIFIC_DATE: Provides the ability to specify a custom date. Displays a date picker.
 * - EARLIEST: Represents the earliest possible instant. Does not show a date picker.
 * <p>
 * The `DEFAULT` value is set to EARLIEST: a reading shows the topic from its beginning.
 * <p>
 * Attributes:
 * - name: A user-friendly name for the start choice.
 * - showDatePicker: Indicates whether a date picker should be displayed for the corresponding choice.
 * - instant: A functional mapping of the corresponding choice to a calculated {@link Instant}.
 */
@AllArgsConstructor
@Getter
public enum StartChoice {
    NOW("Now", false),
    TODAY("Today", false),
    YESTERDAY("Yesterday", false),
    SPECIFIC_DATE("Specific Date", true),
    EARLIEST("Earliest", false),
    ;
    public static final StartChoice DEFAULT = EARLIEST;

    private final String name;
    private final boolean showDatePicker;
    private final Function<Clock, Instant> instant = clock -> switch (this) {
        case NOW -> clock.instant();
        case TODAY -> startOfDay(clock, 0);
        case YESTERDAY -> startOfDay(clock, -1);
        case SPECIFIC_DATE, EARLIEST -> null;
    };

    /**
     * @param clock      clock giving the current day and the time zone
     * @param daysOffset number of days to add to the current day
     * @return the start of the day, in the zone of the clock
     */
    static Instant startOfDay(Clock clock, int daysOffset) {
        return LocalDate.now(clock).plusDays(daysOffset).atStartOfDay(clock.getZone()).toInstant();
    }

    public static StringConverter<StartChoice> getStringConverter() {
        return new StringConverter<>() {
            @Override
            public String toString(StartChoice choice) {
                return choice == null ? "" : choice.getName();
            }

            @Override
            public StartChoice fromString(String string) {
                if (string == null) {
                    return null;
                }
                for (StartChoice c : StartChoice.values()) {
                    if (c.getName().equals(string)) {
                        return c;
                    }
                }
                return null;
            }
        };
    }
}
