package alebuc.torchlight.model;

import alebuc.torchlight.model.consumer.EndChoice;
import alebuc.torchlight.model.consumer.StartChoice;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class EventFilterTest {

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    /**
     * 2026-03-10 15:00 in Paris (UTC+1).
     */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-03-10T14:00:00Z"), PARIS);

    private static EventFilter.EventFilterBuilder builder() {
        return EventFilter.builder().clock(CLOCK);
    }

    @Test
    void defaults_showTheWholeTopic() {
        EventFilter filter = builder().build();

        assertThat(filter.startChoice()).isEqualTo(StartChoice.EARLIEST);
        assertThat(filter.endChoice()).isEqualTo(EndChoice.NO_LIMIT);
        assertThat(filter.startInstant()).isNull();
        assertThat(filter.endInstant()).isNull();
    }

    @Test
    void now_startsAtTheCurrentInstant() {
        assertThat(builder().startChoice(StartChoice.NOW).build().startInstant()).isEqualTo(CLOCK.instant());
    }

    @Test
    void earliestToNoLimit_matchesEverything() {
        EventFilter filter = builder().startChoice(StartChoice.EARLIEST).endChoice(EndChoice.NO_LIMIT).build();

        assertThat(filter.startInstant()).isNull();
        assertThat(filter.endInstant()).isNull();
        assertThat(filter.matches(Instant.EPOCH)).isTrue();
        assertThat(filter.matches(Instant.parse("2100-01-01T00:00:00Z"))).isTrue();
    }

    @Test
    void today_coversTheLocalDay() {
        EventFilter filter = builder().startChoice(StartChoice.TODAY).endChoice(EndChoice.TODAY).build();

        assertThat(filter.startInstant()).isEqualTo(Instant.parse("2026-03-09T23:00:00Z"));
        assertThat(filter.endInstant()).isEqualTo(Instant.parse("2026-03-10T23:00:00Z"));
        assertThat(filter.matches(Instant.parse("2026-03-09T22:59:59Z"))).isFalse();
        assertThat(filter.matches(Instant.parse("2026-03-09T23:00:00Z"))).isTrue();
        assertThat(filter.matches(Instant.parse("2026-03-10T22:59:59Z"))).isTrue();
    }

    @Test
    void specificDates_areReadInTheZoneOfTheClock() {
        EventFilter filter = builder()
                .startChoice(StartChoice.SPECIFIC_DATE).startLocalDateTime(LocalDateTime.parse("2026-03-01T08:00:00"))
                .endChoice(EndChoice.SPECIFIC_DATE).endLocalDateTime(LocalDateTime.parse("2026-03-01T09:00:00"))
                .build();

        assertThat(filter.startInstant()).isEqualTo(Instant.parse("2026-03-01T07:00:00Z"));
        assertThat(filter.endInstant()).isEqualTo(Instant.parse("2026-03-01T08:00:00Z"));
    }

    @Test
    void specificDateWithoutDate_hasNoBound() {
        EventFilter filter = builder().startChoice(StartChoice.SPECIFIC_DATE).endChoice(EndChoice.SPECIFIC_DATE).build();

        assertThat(filter.startInstant()).isNull();
        assertThat(filter.endInstant()).isNull();
    }

    @Test
    void bounds_areIncluded() {
        Instant start = Instant.parse("2026-01-01T00:00:00Z");
        Instant end = Instant.parse("2026-01-02T00:00:00Z");
        EventFilter filter = builder().startInstant(start).endInstant(end).build();

        assertThat(filter.matches(start)).isTrue();
        assertThat(filter.matches(end)).isTrue();
        assertThat(filter.matches(start.minusMillis(1))).isFalse();
        assertThat(filter.matches(end.plusMillis(1))).isFalse();
    }

    @Test
    void nowToNow_isASingleInstant() {
        EventFilter filter = builder().startChoice(StartChoice.NOW).endChoice(EndChoice.NOW).build();

        assertThat(filter.startInstant()).isEqualTo(filter.endInstant());
    }
}
