package io.github.rj_4.spendcairn.reporting.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.reporting.model.ComparisonDates;
import io.github.rj_4.spendcairn.reporting.model.DateRange;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The days that a comparison counts (ANA-4). */
class ComparisonResolverTest {

    /**
     * The current month counts up to today against the same day numbers of the other month, or all of it if
     * it is shorter. A past month counts in full on both sides.
     *
     * @param now      the moment of the request
     * @param month    the month asked for, or nothing
     * @param with     the other month asked for, or nothing
     * @param from     the expected first day
     * @param to       the expected last day
     * @param withFrom the expected first day of the other month
     * @param withTo   the expected last day of the other month
     *
     * Throws no exceptions.
     */
    @ParameterizedTest
    @CsvSource({
        "2025-12-23T06:00:00Z, , , 2025-12-01, 2025-12-23, 2025-11-01, 2025-11-23",
        // Already the 24th in India.
        "2025-12-23T18:30:00Z, , , 2025-12-01, 2025-12-24, 2025-11-01, 2025-11-24",
        "2026-03-31T06:00:00Z, , , 2026-03-01, 2026-03-31, 2026-02-01, 2026-02-28",
        "2024-03-31T06:00:00Z, , , 2024-03-01, 2024-03-31, 2024-02-01, 2024-02-29",
        "2026-03-29T06:00:00Z, 2026-03, , 2026-03-01, 2026-03-29, 2026-02-01, 2026-02-28",
        "2026-02-28T06:00:00Z, , , 2026-02-01, 2026-02-28, 2026-01-01, 2026-01-28",
        "2024-02-29T06:00:00Z, , 2023-02, 2024-02-01, 2024-02-29, 2023-02-01, 2023-02-28",
        "2025-02-28T06:00:00Z, , 2024-02, 2025-02-01, 2025-02-28, 2024-02-01, 2024-02-28",
        "2026-01-15T06:00:00Z, , , 2026-01-01, 2026-01-15, 2025-12-01, 2025-12-15",
        "2026-04-15T06:00:00Z, 2026-02, , 2026-02-01, 2026-02-28, 2026-01-01, 2026-01-31",
        "2026-04-15T06:00:00Z, 2026-03, , 2026-03-01, 2026-03-31, 2026-02-01, 2026-02-28",
        "2026-04-15T06:00:00Z, 2026-01, , 2026-01-01, 2026-01-31, 2025-12-01, 2025-12-31",
        "2026-04-15T06:00:00Z, 2025-02, 2024-02, 2025-02-01, 2025-02-28, 2024-02-01, 2024-02-29",
        "2026-04-15T06:00:00Z, , 2025-04, 2026-04-01, 2026-04-15, 2025-04-01, 2025-04-15",
        "2026-04-15T06:00:00Z, 1901-01, 1900-01, 1901-01-01, 1901-01-31, 1900-01-01, 1900-01-31"
    })
    void ana4TheDaysOfBothMonths(Instant now, String month, String with, LocalDate from, LocalDate to,
            LocalDate withFrom, LocalDate withTo) {
        ComparisonDates dates = new ComparisonResolver(new PeriodResolver(Clock.fixed(now, ZoneOffset.UTC)))
                .resolve(month, with);

        assertThat(dates).isEqualTo(new ComparisonDates(YearMonth.from(from), YearMonth.from(withFrom),
                new DateRange(from, to), new DateRange(withFrom, withTo)));
    }
}
