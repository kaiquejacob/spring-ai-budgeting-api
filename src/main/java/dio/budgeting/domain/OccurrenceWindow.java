package dio.budgeting.domain;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;

public record OccurrenceWindow(Instant fromInclusive, Instant toExclusive) {

    public static OccurrenceWindow currentMonth(Clock clock) {
        var today = LocalDate.now(clock);
        var zone = clock.getZone();
        return new OccurrenceWindow(today.withDayOfMonth(1).atStartOfDay(zone).toInstant(),
                today.plusDays(1).atStartOfDay(zone).toInstant());
    }

    public static OccurrenceWindow lastMonth(Clock clock) {
        var monthStart = LocalDate.now(clock).withDayOfMonth(1);
        var zone = clock.getZone();
        return new OccurrenceWindow(monthStart.minusMonths(1).atStartOfDay(zone).toInstant(),
                monthStart.atStartOfDay(zone).toInstant());
    }
}
