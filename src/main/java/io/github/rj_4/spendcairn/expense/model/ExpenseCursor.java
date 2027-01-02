package io.github.rj_4.spendcairn.expense.model;

import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.expense.entity.Expense;
import io.github.rj_4.spendcairn.expense.enums.ExpenseSort;
import io.github.rj_4.spendcairn.reporting.model.DateRange;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;

/**
 * A place in the list of expenses: the values that order it (LIST-4, LIST-7). A page starts after one. The app
 * gets it as opaque text and sends it back as it is. It is not secret or signed: every query names the
 * user, so a changed one only moves the caller within their own list.
 *
 * @param amount    the own expense in an order by amount, or null in an order by date
 * @param date      the expense date
 * @param createdAt when the expense was added
 * @param id        the ID of the expense
 */
public record ExpenseCursor(BigDecimal amount, LocalDate date, Instant createdAt, UUID id) {

    /** Longer than any text that {@link #text()} makes, so that no more than this is decoded. */
    private static final int LONGEST = 200;

    /** Above every own expense, which is at most 10,00,00,000 rupees (MON-8). */
    private static final BigDecimal ABOVE_EVERY_AMOUNT = new BigDecimal("100000001");

    /** Below every own expense, which is at least 0. */
    private static final BigDecimal BELOW_EVERY_AMOUNT = BigDecimal.ONE.negate();

    // The limits of the digits keep the values within what PostgreSQL stores. The amount is there only in an
    // order by amount, so that a place of the other kind of order is told apart.
    private static final Pattern FORM = Pattern.compile("(?:([0-9]{1,9}(?:\\.[0-9]{1,2})?)\\|)?"
            + "([0-9]{4}-[0-9]{2}-[0-9]{2})\\|([0-9]{1,17})\\|"
            + "([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})");

    /**
     * Gives the place before the first expense of a period in an order.
     *
     * @param sort  the order
     * @param range the period
     * @return a place that every expense of the period comes after
     * @throws DateTimeException if the order starts with the newest and the period ends on the last day
     *                           that Java has
     */
    public static ExpenseCursor before(ExpenseSort sort, DateRange range) {
        UUID lowest = new UUID(0, 0);
        return switch (sort) {
            case NEWEST -> new ExpenseCursor(null, range.to().plusDays(1), Instant.EPOCH, lowest);
            // Every expense was added after 1970, so this is before all of the first day.
            case OLDEST -> new ExpenseCursor(null, range.from(), Instant.EPOCH, lowest);
            case AMOUNT_HIGH -> new ExpenseCursor(ABOVE_EVERY_AMOUNT, range.to(), Instant.EPOCH, lowest);
            case AMOUNT_LOW -> new ExpenseCursor(BELOW_EVERY_AMOUNT, range.to(), Instant.EPOCH, lowest);
        };
    }

    /**
     * Gives the place of an expense in an order.
     *
     * @param sort    the order
     * @param expense the stored expense
     * @return its place
     *
     * Throws no exceptions.
     */
    public static ExpenseCursor of(ExpenseSort sort, Expense expense) {
        return new ExpenseCursor(sort.byAmount() ? expense.getMyExpenseAmount() : null, expense.getExpenseDate(),
                expense.getCreatedAt(), expense.getId());
    }

    /**
     * Reads the text that {@link #text()} made.
     *
     * @param sort the order that the place is used in
     * @param text what was sent
     * @return the place
     * @throws ApiException 400 {@code INVALID_REQUEST} if the text does not name a place, or names one of an
     *                      order by date for an order by amount or the other way round
     */
    public static ExpenseCursor read(ExpenseSort sort, String text) {
        if (text.length() <= LONGEST) {
            try {
                Matcher parts = FORM.matcher(
                        new String(Base64.getUrlDecoder().decode(text), StandardCharsets.US_ASCII));
                if (parts.matches() && (parts.group(1) != null) == sort.byAmount()) {
                    return new ExpenseCursor(parts.group(1) == null ? null : new BigDecimal(parts.group(1)),
                            LocalDate.parse(parts.group(2)),
                            Instant.EPOCH.plus(Long.parseLong(parts.group(3)), ChronoUnit.MICROS),
                            UUID.fromString(parts.group(4)));
                }
            } catch (IllegalArgumentException | DateTimeException notACursor) {
                // Not base64, or a day that no calendar has. Answered below.
            }
        }
        throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "The cursor is not valid.");
    }

    /**
     * Writes the place as the text that the app sends back.
     *
     * @return base64 for addresses
     * @throws ArithmeticException if the time is too far from 1970 for a number of microseconds
     */
    public String text() {
        String parts = date + "|" + ChronoUnit.MICROS.between(Instant.EPOCH, createdAt) + "|" + id;
        if (amount != null) {
            // Without trailing zeros, because the stored number of decimal places varies.
            parts = amount.stripTrailingZeros().toPlainString() + "|" + parts;
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(parts.getBytes(StandardCharsets.US_ASCII));
    }
}
