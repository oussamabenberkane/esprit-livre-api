package com.oussamabenberkane.espritlivre.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class SearchPeriodTest {

    @Test
    void today_startsAtAlgiersMidnight() {
        // 22:30 UTC = 23:30 in Algiers (UTC+1): still the 7th there
        Clock clock = Clock.fixed(Instant.parse("2026-12-07T22:30:00Z"), ZoneOffset.UTC);

        SearchPeriod today = SearchPeriod.of(0, clock);

        assertThat(today.start()).isEqualTo(Instant.parse("2026-12-06T23:00:00Z"));
        assertThat(today.days()).containsExactly(LocalDate.of(2026, 12, 7));
        assertThat(today.previousStart()).isEqualTo(Instant.parse("2026-12-05T23:00:00Z"));
    }

    @Test
    void thirtyDays_previousIsAdjacent() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneOffset.UTC);

        SearchPeriod p = SearchPeriod.of(30, clock);

        assertThat(p.previousEnd()).isEqualTo(p.start());
        assertThat(Duration.between(p.previousStart(), p.previousEnd())).isEqualTo(Duration.ofDays(30));
        assertThat(p.days()).hasSize(30).endsWith(LocalDate.of(2026, 12, 7));
        assertThat(p.previousDays().get(29)).isEqualTo(LocalDate.of(2026, 11, 7));
    }
}
