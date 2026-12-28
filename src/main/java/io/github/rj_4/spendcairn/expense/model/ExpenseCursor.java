package io.github.rj_4.spendcairn.expense.model;

import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.expense.entity.Expense;
import io.github.rj_4.spendcairn.reporting.model.DateRange;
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
 * A place in the list of expenses: the values that order it (LIST-4). A page starts after one. The app
 * gets it as opaque text and sends it back as it is. It is not secret or signed: every query names the
 * user, so a changed one only moves the caller within their own list.
 *
 * @param date      the expense date
 * @param createdAt when the expense was added
 * @param id        the ID of the expense
 */
public record ExpenseCursor(LocalDate date, Instant createdAt, UUID id) {

    /** Longer than any text that {@link #text()} makes, so that no more than this is decoded. */
    private static final int LONGEST = 200;

    // The limits of the digits keep the values within what PostgreSQL stores.
    private static final Pattern FORM = Pattern.compile("([0-9]{4}-[0-9]{2}-[0-9]{2})\\|([0-9]{1,17})\\|"
            + "([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})");

    /**
     * Gives the place before the first expense of a period.
     *
     * @param range the period
     * @return a place that every expense of the period comes after
     * @throws DateTimeException if the period ends on the last day that Java has
     */
    public static ExpenseCursor before(DateRange range) {
        return new ExpenseCursor(range.to().plusDays(1), Instant.EPOCH, new UUID(0, 0));
    }

    /**
     * Gives the place of an expense.
     *
     * @param expense the stored expense
     * @return its place
     *
     * Throws no exceptions.
     */
    public static ExpenseCursor of(Expense expense) {
        return new ExpenseCursor(expense.getExpenseDate(), expense.getCreatedAt(), expense.getId());
    }

    /**
     * Reads the text that {@link #text()} made.
     *
     * @param text what was sent
     * @return the place
     * @throws ApiException 400 {@code INVALID_REQUEST} if the text does not name a place
     */
    public static ExpenseCursor read(String text) {
        if (text.length() <= LONGEST) {
            try {
                Matcher parts = FORM.matcher(
                        new String(Base64.getUrlDecoder().decode(text), StandardCharsets.US_ASCII));
                if (parts.matches()) {
                    return new ExpenseCursor(LocalDate.parse(parts.group(1)),
                            Instant.EPOCH.plus(Long.parseLong(parts.group(2)), ChronoUnit.MICROS),
                            UUID.fromString(parts.group(3)));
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
        return Base64.getUrlEncoder().withoutPadding().encodeToString(parts.getBytes(StandardCharsets.US_ASCII));
    }
}
