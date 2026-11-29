package alebuc.torchlight.model;

import alebuc.torchlight.model.consumer.EndChoice;
import alebuc.torchlight.model.consumer.StartChoice;
import lombok.Builder;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

public record EventFilter(
        StartChoice startChoice,
        LocalDateTime startLocalDateTime,
        EndChoice endChoice,
        LocalDateTime endLocalDateTime,
        Clock clock,
        Instant startInstant,
        Instant endInstant
) {

    /**
     * Constructs an EventFilter object that represents filters with specified start and end choices, date-time values,
     * time zone, and instants for filtering events.
     *
     * @param startChoice        the choice describing the start of the event filter duration; if null, defaults to StartChoice.DEFAULT
     * @param startLocalDateTime the specific local date-time used if the start choice is StartChoice.SPECIFIC_DATE; can be null if not relevant
     * @param endChoice          the choice describing the end of the event filter duration; if null, defaults to EndChoice.DEFAULT
     * @param endLocalDateTime   the specific local date-time used if the end choice is EndChoice.SPECIFIC_DATE; can be null if not relevant
     * @param clock              the clock giving the current instant and the time zone used to localize date-time
     *                           calculations; defaults to the system clock in the default time zone if null
     * @param startInstant       the exact start instant of the event filter duration; if null, it is computed based on startChoice
     * @param endInstant         the exact end instant of the event filter duration; if null, it is computed based on endChoice
     */
    @Builder
    public EventFilter(
            StartChoice startChoice,
            LocalDateTime startLocalDateTime,
            EndChoice endChoice,
            LocalDateTime endLocalDateTime,
            Clock clock,
            Instant startInstant,
            Instant endInstant
    ) {
        StartChoice effectiveStartChoice = (startChoice != null) ? startChoice : StartChoice.DEFAULT;
        EndChoice effectiveEndChoice = (endChoice != null) ? endChoice : EndChoice.DEFAULT;
        Clock effectiveClock = (clock != null) ? clock : Clock.systemDefaultZone();
        // Every bound is computed from the same instant.
        Clock fixedClock = Clock.fixed(effectiveClock.instant(), effectiveClock.getZone());
        ZoneId effectiveZoneId = fixedClock.getZone();

        Instant computedStartInstant = (startInstant != null)
                ? startInstant
                : computeStartInstant(effectiveStartChoice, startLocalDateTime, fixedClock, effectiveZoneId);

        Instant computedEndInstant = (endInstant != null)
                ? endInstant
                : computeEndInstant(effectiveEndChoice, endLocalDateTime, fixedClock, effectiveZoneId);

        this.startChoice = effectiveStartChoice;
        this.startLocalDateTime = startLocalDateTime;
        this.endChoice = effectiveEndChoice;
        this.endLocalDateTime = endLocalDateTime;
        this.clock = fixedClock;
        this.startInstant = computedStartInstant;
        this.endInstant = computedEndInstant;
    }

    /**
     * Tells whether an event is in the time range of this filter. Both bounds are included; a {@code null} bound
     * means no limit.
     *
     * @param timestamp timestamp of the event
     * @return {@code true} if the event is retained by this filter
     */
    public boolean matches(Instant timestamp) {
        boolean afterStart = startInstant == null || !timestamp.isBefore(startInstant);
        boolean beforeEnd = endInstant == null || !timestamp.isAfter(endInstant);
        return afterStart && beforeEnd;
    }

    /**
     * Computes the start {@link Instant} based on the provided parameters and {@link StartChoice}.
     *
     * @param choice           the {@link StartChoice} that determines the starting point for the {@link Instant}
     * @param specificDateTime a specific {@link LocalDateTime} used when {@link StartChoice#SPECIFIC_DATE} is selected
     * @param clock            the {@link Clock} used for time-based computations
     * @param zoneId           the {@link ZoneId} used to convert the {@link LocalDateTime} to an {@link Instant}
     * @return the calculated start {@link Instant} based on the provided inputs, or null if no start {@link Instant} is determined
     */
    private static Instant computeStartInstant(StartChoice choice,
                                               LocalDateTime specificDateTime,
                                               Clock clock,
                                               ZoneId zoneId) {
        if (choice == StartChoice.SPECIFIC_DATE) {
            if (specificDateTime == null) {
                return null;
            }
            return specificDateTime.atZone(zoneId).toInstant();
        }

        if (choice == StartChoice.EARLIEST) {
            return null;
        }

        return choice.getInstant().apply(clock);
    }

    /**
     * Computes the end instant based on the provided end choice, specific date-time, clock, and time zone.
     *
     * @param choice           The {@link EndChoice} that determines the basis for the end instant.
     *                         If it is NO_LIMIT, the method will return null.
     * @param specificDateTime The specific date-time to use when the choice is {@link EndChoice#SPECIFIC_DATE}.
     *                         If null and the choice is SPECIFIC_DATE, the method will return null.
     * @param clock            The {@link Clock} used to compute time-based values (e.g., NOW, TODAY, YESTERDAY).
     * @param zoneId           The {@link ZoneId} representing the time zone in which date-time conversions take place.
     * @return An {@link Instant} representing the computed end time, or null if no valid instant can be determined.
     */
    private static Instant computeEndInstant(EndChoice choice,
                                             LocalDateTime specificDateTime,
                                             Clock clock,
                                             ZoneId zoneId) {
        if (choice == EndChoice.NO_LIMIT) {
            return null;
        }

        if (choice == EndChoice.SPECIFIC_DATE) {
            if (specificDateTime == null) {
                return null;
            }
            return specificDateTime.atZone(zoneId).toInstant();
        }

        return choice.getInstant().apply(clock);
    }
}
