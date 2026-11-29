package alebuc.torchlight.model.consumer;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class DayChoiceTest {

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    /**
     * 2026-07-15 00:30 in Paris (summer time, UTC+2): still 2026-07-14 in UTC.
     */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-07-14T22:30:00Z"), PARIS);

    @Test
    void startToday_isLocalMidnight() {
        assertThat(StartChoice.TODAY.getInstant().apply(CLOCK)).isEqualTo(Instant.parse("2026-07-14T22:00:00Z"));
    }

    @Test
    void startYesterday_isPreviousLocalMidnight() {
        assertThat(StartChoice.YESTERDAY.getInstant().apply(CLOCK)).isEqualTo(Instant.parse("2026-07-13T22:00:00Z"));
    }

    @Test
    void endToday_isNextLocalMidnight() {
        assertThat(EndChoice.TODAY.getInstant().apply(CLOCK)).isEqualTo(Instant.parse("2026-07-15T22:00:00Z"));
    }

    @Test
    void endYesterday_isTodayLocalMidnight() {
        assertThat(EndChoice.YESTERDAY.getInstant().apply(CLOCK)).isEqualTo(Instant.parse("2026-07-14T22:00:00Z"));
    }

    @Test
    void yesterdayToYesterday_coversTheWholeDay() {
        Instant start = StartChoice.YESTERDAY.getInstant().apply(CLOCK);
        Instant end = EndChoice.YESTERDAY.getInstant().apply(CLOCK);
        assertThat(java.time.Duration.between(start, end)).hasHours(24);
    }

    @Test
    void today_followsWinterTime() {
        Clock winter = Clock.fixed(Instant.parse("2026-01-10T12:00:00Z"), PARIS);
        assertThat(StartChoice.TODAY.getInstant().apply(winter)).isEqualTo(Instant.parse("2026-01-09T23:00:00Z"));
    }
}
