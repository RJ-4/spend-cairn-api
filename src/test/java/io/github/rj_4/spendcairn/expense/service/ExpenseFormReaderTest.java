package io.github.rj_4.spendcairn.expense.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.expense.model.ExpenseForm;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Which expense dates are taken at a given moment, which the API tests cannot choose. */
class ExpenseFormReaderTest {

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
        ExpenseFormReader expenseFormReader = new ExpenseFormReader(Clock.fixed(now, ZoneOffset.UTC));

        assertThat(expenseFormReader.read(form(date)).date()).isEqualTo(date);
        assertThatThrownBy(() -> expenseFormReader.read(form(date.plusDays(1)))).isInstanceOf(ApiException.class);
    }

    /**
     * The earliest date that is taken is 1 January 1900.
     *
     * Throws no exceptions.
     */
    @Test
    void exp5ADateBefore1900IsRefused() {
        ExpenseFormReader expenseFormReader = new ExpenseFormReader(Clock.systemUTC());
        LocalDate earliest = LocalDate.of(1900, 1, 1);

        assertThat(expenseFormReader.read(form(earliest)).date()).isEqualTo(earliest);
        assertThatThrownBy(() -> expenseFormReader.read(form(earliest.minusDays(1))))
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
    private static ExpenseForm form(LocalDate date) {
        return new ExpenseForm(UUID.randomUUID().toString(), date.toString(), "Test expense", null, "UPI", "500",
                null, null, null, null);
    }
}
