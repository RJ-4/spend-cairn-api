package io.github.rj_4.spendcairn.expense.service;

import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.common.UserTransaction;
import io.github.rj_4.spendcairn.expense.dto.ExpenseListRequest;
import io.github.rj_4.spendcairn.expense.entity.Expense;
import io.github.rj_4.spendcairn.expense.enums.Category;
import io.github.rj_4.spendcairn.expense.model.ExpensePage;
import io.github.rj_4.spendcairn.expense.repository.ExpenseRepository;
import io.github.rj_4.spendcairn.reporting.model.DateRange;
import io.github.rj_4.spendcairn.reporting.model.Totals;
import io.github.rj_4.spendcairn.reporting.service.PeriodResolver;
import io.github.rj_4.spendcairn.reporting.service.ReportingService;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * The rules of the list of expenses (LIST-2, LIST-3, LIST-4). The period comes from
 * {@link PeriodResolver} and the totals from {@link ReportingService}: this class adds up nothing.
 */
@Service
public class ExpenseListService {

    /** The most expenses on one page. */
    private static final int PAGE_SIZE = 30;

    private final PeriodResolver periodResolver;
    private final ReportingService reportingService;
    private final ExpenseRepository expenseRepository;
    private final UserTransaction userTransaction;
    private final ExpenseDetailsMapper expenseDetailsMapper;

    /**
     * Creates the service.
     *
     * @param periodResolver       turns the period into two days
     * @param reportingService     adds up the matching expenses
     * @param expenseRepository    reads the expenses
     * @param userTransaction      runs the database work for one user
     * @param expenseDetailsMapper copies the rows into what is given
     *
     * Throws no exceptions.
     */
    ExpenseListService(PeriodResolver periodResolver, ReportingService reportingService,
            ExpenseRepository expenseRepository, UserTransaction userTransaction,
            ExpenseDetailsMapper expenseDetailsMapper) {
        this.periodResolver = periodResolver;
        this.reportingService = reportingService;
        this.expenseRepository = expenseRepository;
        this.userTransaction = userTransaction;
        this.expenseDetailsMapper = expenseDetailsMapper;
    }

    /**
     * Gives one page of a user's expenses of a period, in all categories or in any of the named ones
     * (LIST-2), with the totals of all that match (LIST-3).
     *
     * @param userId  the user of the session
     * @param request what the caller sent
     * @return at most 30 expenses, newest expense date first (LIST-4)
     * @throws ApiException 400 {@code INVALID_REQUEST} if the period, a date, a category or the cursor is
     *                      refused, or a parameter other than the category is sent twice. The text of
     *                      the refusal repeats nothing.
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public ExpensePage list(UUID userId, ExpenseListRequest request) {
        DateRange range = periodResolver.resolve(one(request.period()), one(request.from()), one(request.to()));
        Set<Category> categories = categories(request.category());
        String cursor = one(request.cursor());
        ExpenseCursor after = cursor == null ? ExpenseCursor.before(range) : ExpenseCursor.read(cursor);

        // One more than a page, to tell whether anything follows it.
        List<Expense> found = userTransaction.execute(userId, () -> expenseRepository.findPage(userId,
                range.from(), range.to(), categories.isEmpty() ? EnumSet.allOf(Category.class) : categories,
                after.date(), after.createdAt(), after.id(), Limit.of(PAGE_SIZE + 1)));
        List<Expense> page = found.size() > PAGE_SIZE ? found.subList(0, PAGE_SIZE) : found;
        String next = found.size() > PAGE_SIZE ? ExpenseCursor.of(page.getLast()).text() : null;
        Totals totals = reportingService.totals(userId, range, categories.stream().map(Category::name).toList());

        return new ExpensePage(range.from(), range.to(), totals,
                page.stream().map(expenseDetailsMapper::details).toList(), next);
    }

    /**
     * Gives the value of a parameter that may be sent once.
     *
     * @param values every value that was sent, or null
     * @return the value, or null if the parameter was not sent
     * @throws ApiException 400 {@code INVALID_REQUEST} if it was sent twice or more
     */
    private static String one(List<String> values) {
        if (values == null) {
            return null;
        }
        if (values.size() != 1) {
            throw refused("A parameter is sent more than once.");
        }
        return values.getFirst();
    }

    /**
     * Reads the categories of the filter, each written exactly as its code.
     *
     * @param codes every value that was sent, or null
     * @return the categories, or none if none was sent
     * @throws ApiException 400 {@code INVALID_REQUEST} if a value is not the code of a category
     */
    private static Set<Category> categories(List<String> codes) {
        Set<Category> categories = EnumSet.noneOf(Category.class);
        for (String code : codes == null ? List.<String>of() : codes) {
            try {
                categories.add(Category.valueOf(code));
            } catch (IllegalArgumentException unknown) {
                throw refused("Not a known category.");
            }
        }
        return categories;
    }

    /**
     * Makes the refusal of a parameter.
     *
     * @param detail a fixed sentence, which repeats nothing that was sent
     * @return the refusal
     *
     * Throws no exceptions.
     */
    private static ApiException refused(String detail) {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", detail);
    }
}
