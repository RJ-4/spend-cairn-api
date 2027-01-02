package io.github.rj_4.spendcairn.expense.service;

import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.common.ClockConfig;
import io.github.rj_4.spendcairn.common.IdText;
import io.github.rj_4.spendcairn.expense.dto.request.ExpenseAddRequest;
import io.github.rj_4.spendcairn.expense.dto.request.ExpenseEditRequest;
import io.github.rj_4.spendcairn.expense.enums.Category;
import io.github.rj_4.spendcairn.expense.enums.PaymentMode;
import io.github.rj_4.spendcairn.expense.enums.RepaymentStatus;
import io.github.rj_4.spendcairn.expense.model.ExpenseDetails;
import io.github.rj_4.spendcairn.expense.model.NewExpense;
import io.github.rj_4.spendcairn.reporting.model.DateRange;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Checks what a caller sent for an expense, a new one or an edit, and turns it into values that can be
 * stored (MON-1 to MON-4, MON-8, EXP-5). It reports every refused field at once, and no message repeats
 * a sent value.
 */
@Component
class ExpenseRequestReader {

    /** The largest amount of an expense, 10,00,00,000 rupees (MON-8). */
    private static final BigDecimal LARGEST_AMOUNT = new BigDecimal("100000000");

    private static final int LONGEST_DESCRIPTION = 200;
    private static final int LONGEST_NOTES = 1000;

    private static final Pattern DATE_FORM = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");

    /** Digits with at most 2 decimals: no sign, no exponent, no spaces. */
    private static final Pattern AMOUNT_FORM = Pattern.compile("[0-9]+(\\.[0-9]{1,2})?");

    private static final String REQUIRED = "Required.";

    /** The most collections of an expense: as many as a user can have (COL-1). */
    private static final int MOST_COLLECTIONS = 200;

    private final Clock clock;

    /**
     * Creates the check.
     *
     * @param clock tells the time, from which today's date in India follows
     *
     * Throws no exceptions.
     */
    ExpenseRequestReader(Clock clock) {
        this.clock = clock;
    }

    /**
     * Checks a sent expense, fills in the defaults and trims the description.
     *
     * @param request what the caller sent
     * @return the expense to store
     * @throws ApiException 400 {@code INVALID_EXPENSE} if any field is refused, with the property
     *                      {@code errors}: one message for each refused field, under its name in the
     *                      request
     */
    NewExpense read(ExpenseAddRequest request) {
        return read(request, RepaymentStatus.PENDING);
    }

    /**
     * Checks an edit (EXP-6): the sent values are put over the stored ones, and the expense as it would
     * then be is checked by the rules of a new one. So a refused field can be one that was not sent, such
     * as the stored amount expected back when the amount paid is lowered below it. A stored repayment status
     * stays unless one is sent or nothing is expected back any more (MON-4).
     *
     * @param stored  the expense as it is stored
     * @param changes what the caller sent
     * @return the values to store, with the category null if none was sent
     * @throws ApiException 400 {@code INVALID_EXPENSE} as {@link #read(ExpenseAddRequest)} says
     */
    NewExpense readEdit(ExpenseDetails stored, ExpenseEditRequest changes) {
        ExpenseAddRequest after = new ExpenseAddRequest(
                stored.id().toString(),
                sentOr(changes.date(), stored.date().toString()),
                sentOr(changes.description(), stored.description()),
                sentOr(changes.notes(), stored.notes()),
                sentOr(changes.paymentMode(), stored.paymentMode().name()),
                sentOr(changes.billAmount(), text(stored.billAmount())),
                sentOr(changes.paidAmount(), text(stored.paidAmount())),
                sentOr(changes.expectedBackAmount(), text(stored.expectedBackAmount())),
                changes.repaymentStatus(),
                changes.category(),
                changes.collectionIds());
        return read(after, stored.repaymentStatus() == null ? RepaymentStatus.PENDING : stored.repaymentStatus());
    }

    /**
     * Reads the version that an edit started from (EXP-7). Any whole number is taken: whether it is the
     * stored one is for the caller to tell.
     *
     * @param value what was sent, or null
     * @return the number
     * @throws ApiException 400 {@code INVALID_EXPENSE} with {@code errors.version} if none was sent or it
     *                      is not a whole JSON number
     */
    BigInteger version(Object value) {
        // What the JSON reader gives for a number without a decimal point or an exponent.
        if (value instanceof Integer || value instanceof Long || value instanceof BigInteger) {
            return new BigInteger(value.toString());
        }
        throw invalid(Map.of("version", value == null ? REQUIRED : "Must be a whole number."));
    }

    /**
     * Checks every field of an expense.
     *
     * @param request      the values of all fields
     * @param statusIfNone the repayment status if none is given and an amount is expected back
     * @return the values to store
     * @throws ApiException 400 {@code INVALID_EXPENSE} as {@link #read(ExpenseAddRequest)} says
     */
    private NewExpense read(ExpenseAddRequest request, RepaymentStatus statusIfNone) {
        Map<String, String> errors = new LinkedHashMap<>();
        UUID id = id(request.id(), errors);
        LocalDate date = date(request.date(), errors);
        String description = description(request.description(), errors);
        String notes = notes(request.notes(), errors);
        PaymentMode paymentMode = paymentMode(request.paymentMode(), errors);

        // An amount that is refused becomes null, and the checks that would need it are left out.
        BigDecimal billAmount = billAmount(request.billAmount(), errors);
        BigDecimal paidAmount = request.paidAmount() == null
                ? billAmount
                : amountUpTo("paidAmount", request.paidAmount(), LARGEST_AMOUNT,
                        "Must be at most " + LARGEST_AMOUNT.toPlainString() + ".", errors);
        BigDecimal expectedBackAmount = request.expectedBackAmount() == null
                ? BigDecimal.ZERO
                : amountUpTo("expectedBackAmount", request.expectedBackAmount(), paidAmount,
                        "Must not be more than the amount paid.", errors);
        RepaymentStatus repaymentStatus =
                repaymentStatus(request.repaymentStatus(), expectedBackAmount, statusIfNone, errors);
        Category category = category(request.category(), errors);
        Set<UUID> collectionIds = collectionIds(request.collectionIds(), errors);

        if (!errors.isEmpty()) {
            throw invalid(errors);
        }
        return new NewExpense(id, date, description, notes, paymentMode, billAmount, paidAmount, expectedBackAmount,
                repaymentStatus, category, collectionIds);
    }

    /**
     * Makes the refusal of an expense.
     *
     * @param errors one message for each refused field
     * @return the refusal
     * @throws NullPointerException if {@code errors} is null or holds a null
     */
    static ApiException invalid(Map<String, String> errors) {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_EXPENSE", "The expense is not valid.",
                Map.of("errors", errors));
    }

    /**
     * Picks the value of an edited field.
     *
     * @param sent   what the caller sent, or null if the field was not sent
     * @param stored the stored value, or null if there is none
     * @return the sent value, or else the stored one
     *
     * Throws no exceptions.
     */
    private static Object sentOr(Object sent, Object stored) {
        return sent != null ? sent : stored;
    }

    /**
     * Writes a stored amount as a caller would send it.
     *
     * @param amount the amount
     * @return the text, such as {@code 500.00}
     * @throws ArithmeticException if the amount has more than 2 decimals, which the database refuses
     */
    private static String text(BigDecimal amount) {
        return amount.setScale(2).toPlainString();
    }

    /**
     * Reads the ID that the app made.
     *
     * @param value  what was sent, or null
     * @param errors takes the message if the value is refused
     * @return the ID, or null if it is refused
     *
     * Throws no exceptions.
     */
    private static UUID id(Object value, Map<String, String> errors) {
        if (value == null) {
            errors.put("id", REQUIRED);
            return null;
        }
        return IdText.uuid(value).orElseGet(() -> {
            errors.put("id", "Must be a UUID.");
            return null;
        });
    }

    /**
     * Reads the expense date, which is not after today in India and not before 1900.
     *
     * @param value  what was sent, or null
     * @param errors takes the message if the value is refused
     * @return the date, or null if it is refused
     *
     * Throws no exceptions.
     */
    private LocalDate date(Object value, Map<String, String> errors) {
        if (value == null) {
            errors.put("date", REQUIRED);
            return null;
        }
        LocalDate date = value instanceof String text && DATE_FORM.matcher(text).matches() ? calendarDate(text) : null;
        if (date == null) {
            errors.put("date", "Must be a date as yyyy-MM-dd.");
        } else if (date.isAfter(ClockConfig.todayInIndia(clock))) {
            errors.put("date", "Must not be after today.");
        } else if (date.isBefore(DateRange.EARLIEST_DATE)) {
            errors.put("date", "Must not be before 1900-01-01.");
        } else {
            return date;
        }
        return null;
    }

    /**
     * Turns text of the form yyyy-MM-dd into a date.
     *
     * @param text digits in that form
     * @return the date, or null if the calendar has none such, such as 30 February
     *
     * Throws no exceptions.
     */
    private static LocalDate calendarDate(String text) {
        try {
            return LocalDate.parse(text);
        } catch (DateTimeException noSuchDay) {
            return null;
        }
    }

    /**
     * Reads the description, without the spaces around it.
     *
     * @param value  what was sent, or null
     * @param errors takes the message if the value is refused
     * @return the text of 1 to 200 characters, or null if it is refused
     *
     * Throws no exceptions.
     */
    private static String description(Object value, Map<String, String> errors) {
        if (value == null) {
            errors.put("description", REQUIRED);
            return null;
        }
        if (!(value instanceof String text)) {
            errors.put("description", "Must be text.");
            return null;
        }
        String description = text.strip();
        if (description.isEmpty()) {
            errors.put("description", REQUIRED);
            return null;
        }
        return storable("description", description, LONGEST_DESCRIPTION, errors);
    }

    /**
     * Reads the notes. Notes of spaces only count as none.
     *
     * @param value  what was sent, or null
     * @param errors takes the message if the value is refused
     * @return the text of at most 1000 characters as it was sent, or null if there are no notes or they
     *         are refused
     *
     * Throws no exceptions.
     */
    private static String notes(Object value, Map<String, String> errors) {
        if (value == null) {
            return null;
        }
        if (!(value instanceof String text)) {
            errors.put("notes", "Must be text.");
            return null;
        }
        return text.isBlank() ? null : storable("notes", text, LONGEST_NOTES, errors);
    }

    /**
     * Checks that PostgreSQL can store a text as it is. It counts characters as code points, so an
     * emoji is one. It takes no character 0, and half of a surrogate pair is no character: the driver
     * would replace it, and a retry would then differ from what is stored.
     *
     * @param field   the name of the field
     * @param text    the text
     * @param longest the most characters that fit
     * @param errors  takes the message if the text is refused
     * @return the text, or null if it is refused
     *
     * Throws no exceptions.
     */
    private static String storable(String field, String text, int longest, Map<String, String> errors) {
        if (text.codePointCount(0, text.length()) > longest) {
            errors.put(field, "Must be at most " + longest + " characters.");
        } else if (text.codePoints().anyMatch(character -> character == 0
                || (character >= Character.MIN_SURROGATE && character <= Character.MAX_SURROGATE))) {
            errors.put(field, "Has a character that cannot be stored.");
        } else {
            return text;
        }
        return null;
    }

    /**
     * Reads the payment mode.
     *
     * @param value  what was sent, or null
     * @param errors takes the message if the value is refused
     * @return the payment mode, or null if it is refused
     *
     * Throws no exceptions.
     */
    private static PaymentMode paymentMode(Object value, Map<String, String> errors) {
        if (value == null) {
            errors.put("paymentMode", REQUIRED);
            return null;
        }
        return code("paymentMode", value, PaymentMode.values(), "Not a known payment mode.", errors);
    }

    /**
     * Reads the bill amount, which is more than 0 and at most the largest amount (MON-1, MON-8).
     *
     * @param value  what was sent, or null
     * @param errors takes the message if the value is refused
     * @return the amount, or null if it is refused
     *
     * Throws no exceptions.
     */
    private static BigDecimal billAmount(Object value, Map<String, String> errors) {
        if (value == null) {
            errors.put("billAmount", REQUIRED);
            return null;
        }
        BigDecimal amount = amount("billAmount", value, errors);
        if (amount != null && (amount.signum() <= 0 || amount.compareTo(LARGEST_AMOUNT) > 0)) {
            errors.put("billAmount", "Must be more than 0 and at most " + LARGEST_AMOUNT.toPlainString() + ".");
            return null;
        }
        return amount;
    }

    /**
     * Reads an amount that has an upper limit: the amount paid (MON-2, MON-8) or the amount expected
     * back (MON-3). It cannot be below 0, because a sign is refused.
     *
     * @param field   the name of the field
     * @param value   what was sent
     * @param limit   the most it may be, or null if the amount that sets it was refused, which leaves this check
     *                out
     * @param tooMuch the message if the amount is more than the limit
     * @param errors  takes the message if the value is refused
     * @return the amount, or null if it is refused
     *
     * Throws no exceptions.
     */
    private static BigDecimal amountUpTo(String field, Object value, BigDecimal limit, String tooMuch,
            Map<String, String> errors) {
        BigDecimal amount = amount(field, value, errors);
        if (amount != null && limit != null && amount.compareTo(limit) > 0) {
            errors.put(field, tooMuch);
            return null;
        }
        return amount;
    }

    /**
     * Reads an amount of rupees. Only text is taken, so that no JSON library reads it as a
     * floating-point number (design section 4).
     *
     * @param field  the name of the field
     * @param value  what was sent
     * @param errors takes the message if the value is refused
     * @return the exact amount, or null if it is refused
     *
     * Throws no exceptions.
     */
    private static BigDecimal amount(String field, Object value, Map<String, String> errors) {
        if (value instanceof String text && AMOUNT_FORM.matcher(text).matches()) {
            return new BigDecimal(text);
        }
        errors.put(field, "Must be text of digits with at most 2 decimals.");
        return null;
    }

    /**
     * Reads the repayment status, which exists only if an amount is expected back (MON-4).
     *
     * @param value              what was sent, or null
     * @param expectedBackAmount the amount expected back, or null if it was refused
     * @param statusIfNone       the status if none was sent and an amount is expected back: Pending for a
     *                           new expense, and the stored one for an edit
     * @param errors takes the message if the value is refused
     * @return the status that was sent, or else {@code statusIfNone} if an amount is expected back, or null
     *         if there is none
     *
     * Throws no exceptions.
     */
    private static RepaymentStatus repaymentStatus(Object value, BigDecimal expectedBackAmount,
            RepaymentStatus statusIfNone, Map<String, String> errors) {
        boolean nothingExpected = expectedBackAmount != null && expectedBackAmount.signum() == 0;
        if (value == null) {
            return expectedBackAmount == null || nothingExpected ? null : statusIfNone;
        }
        if (nothingExpected) {
            errors.put("repaymentStatus", "Allowed only with an expected back amount above 0.");
            return null;
        }
        return code("repaymentStatus", value, RepaymentStatus.values(), "Not a known repayment status.", errors);
    }

    /**
     * Reads the category (CAT-1).
     *
     * @param value  what was sent, or null
     * @param errors takes the message if the value is refused
     * @return the category, or null if none was sent or it is refused
     *
     * Throws no exceptions.
     */
    private static Category category(Object value, Map<String, String> errors) {
        return value == null ? null : code("category", value, Category.values(), "Not a known category.", errors);
    }

    /**
     * Finds the code that was sent, written exactly as it is.
     *
     * @param <E>     the kind of code
     * @param field   the name of the field
     * @param value   what was sent
     * @param codes   the codes that exist
     * @param unknown the message if it is none of them
     * @param errors  takes the message
     * @return the code, or null if it is unknown
     *
     * Throws no exceptions.
     */
    private static <E extends Enum<E>> E code(
            String field, Object value, E[] codes, String unknown, Map<String, String> errors) {
        for (E code : codes) {
            if (code.name().equals(value)) {
                return code;
            }
        }
        errors.put(field, unknown);
        return null;
    }

    /**
     * Reads the collections of an expense: an array of at most 200 IDs. An ID that is sent twice counts
     * once. Whether they are the user's is checked in the database.
     *
     * @param value  what was sent, or null
     * @param errors gets a message under {@code collectionIds} if the value is refused
     * @return the IDs, or null if none were sent or the value is refused
     *
     * Throws no exceptions.
     */
    private static Set<UUID> collectionIds(Object value, Map<String, String> errors) {
        if (value == null) {
            return null;
        }
        if (value instanceof List<?> list && list.size() <= MOST_COLLECTIONS) {
            Set<UUID> ids = new LinkedHashSet<>();
            list.forEach(each -> IdText.uuid(each).ifPresent(ids::add));
            if (list.stream().allMatch(each -> IdText.uuid(each).isPresent())) {
                return ids;
            }
        }
        errors.put("collectionIds", "Must be a list of at most " + MOST_COLLECTIONS + " of your collections.");
        return null;
    }
}
