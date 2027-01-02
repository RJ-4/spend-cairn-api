package io.github.rj_4.spendcairn.expense.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.expense.dto.request.ExpenseAddRequest;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Which expense dates are taken at a given moment, which the API tests cannot choose. */
class ExpenseRequestReaderTest {

    /**
     * "Today" is the date in India, which is 5 hours 30 minutes ahead of UTC.
     *
     * @param now  the moment of the request
     * @param date the last date that is taken then
     *
     * Throws no exceptions.
     */
    @ParameterizedTest
    @CsvSource({"2026-03-31T18:29:59Z, 2026-03-31", "2026-03-31T18:30:00Z, 2026-04-01",
            "2026-12-31T23:00:00Z, 2027-01-01"})
    void exp5ADateAfterTodayInIndiaIsRefused(Instant now, LocalDate date) {
        ExpenseRequestReader expenseRequestReader = new ExpenseRequestReader(Clock.fixed(now, ZoneOffset.UTC));

        assertThat(expenseRequestReader.read(request(date)).date()).isEqualTo(date);
        assertThatThrownBy(() -> expenseRequestReader.read(request(date.plusDays(1)))).isInstanceOf(ApiException.class);
    }

    /**
     * The earliest date that is taken is 1 January 1900.
     *
     * Throws no exceptions.
     */
    @Test
    void exp5ADateBefore1900IsRefused() {
        ExpenseRequestReader expenseRequestReader = new ExpenseRequestReader(Clock.systemUTC());
        LocalDate earliest = LocalDate.of(1900, 1, 1);

        assertThat(expenseRequestReader.read(request(earliest)).date()).isEqualTo(earliest);
        assertThatThrownBy(() -> expenseRequestReader.read(request(earliest.minusDays(1))))
                .isInstanceOf(ApiException.class);
    }

    /**
     * Gives an ordinary request with a date.
     *
     * @param date the expense date
     * @return the request
     *
     * Throws no exceptions.
     */
    private static ExpenseAddRequest request(LocalDate date) {
        return new ExpenseAddRequest(UUID.randomUUID().toString(), date.toString(), "Test expense", null, "UPI", "500",
                null, null, null, null, null);
    }
}
