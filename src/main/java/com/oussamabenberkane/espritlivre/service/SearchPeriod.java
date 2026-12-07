package com.oussamabenberkane.espritlivre.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Stream;

/**
 * An analysis window made of whole calendar days in the business time zone (Africa/Algiers),
 * ending now, and the window of the same length right before it.
 * {@code days = 0} ("Aujourd'hui") and {@code days = 1} both mean "today since midnight".
 */
public record SearchPeriod(Instant start, Instant end, Instant previousStart, Instant previousEnd, List<LocalDate> days) {
    public static final ZoneId ZONE = ZoneId.of("Africa/Algiers");

    public static SearchPeriod of(int days, Clock clock) {
        int n = Math.max(1, days);
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        LocalDate first = today.minusDays(n - 1L);
        Instant start = first.atStartOfDay(ZONE).toInstant();
        Instant previousStart = first.minusDays(n).atStartOfDay(ZONE).toInstant();
        List<LocalDate> dayList = Stream.iterate(first, d -> d.plusDays(1)).limit(n).toList();
        return new SearchPeriod(start, clock.instant(), previousStart, start, dayList);
    }

    /** Days of the previous window, aligned index by index with {@link #days()}. */
    public List<LocalDate> previousDays() {
        return days.stream().map(d -> d.minusDays(days.size())).toList();
    }
}
