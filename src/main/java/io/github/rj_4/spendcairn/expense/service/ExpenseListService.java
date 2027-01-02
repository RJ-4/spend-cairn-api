package io.github.rj_4.spendcairn.expense.service;

import io.github.rj_4.spendcairn.collection.model.NamedCollection;
import io.github.rj_4.spendcairn.collection.service.CollectionService;
import io.github.rj_4.spendcairn.collection.service.ExpenseCollectionsService;
import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.common.UserTransaction;
import io.github.rj_4.spendcairn.expense.dto.request.ExpenseListRequest;
import io.github.rj_4.spendcairn.expense.entity.Expense;
import io.github.rj_4.spendcairn.expense.enums.Category;
import io.github.rj_4.spendcairn.expense.enums.ExpenseSort;
import io.github.rj_4.spendcairn.expense.mapper.ExpenseDetailsMapper;
import io.github.rj_4.spendcairn.expense.model.ExpenseCursor;
import io.github.rj_4.spendcairn.expense.model.ExpensePage;
import io.github.rj_4.spendcairn.expense.repository.ExpenseRepository;
import io.github.rj_4.spendcairn.reporting.model.DateRange;
import io.github.rj_4.spendcairn.reporting.model.DayTotal;
import io.github.rj_4.spendcairn.reporting.model.DescriptionSearch;
import io.github.rj_4.spendcairn.reporting.model.Totals;
import io.github.rj_4.spendcairn.reporting.service.PeriodResolver;
import io.github.rj_4.spendcairn.reporting.service.ReportingService;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * The rules of the list of expenses (LIST-2 to LIST-7). The period comes from
 * {@link PeriodResolver}, and the totals of the list and of its days from {@link ReportingService}: this
 * class adds up nothing.
 */
@Service
public class ExpenseListService {

    /** The most expenses on one page. */
    private static final int PAGE_SIZE = 30;

    /** The most characters of a search, those of the longest description (MON-8). */
    private static final int LONGEST_SEARCH = 200;

    private final PeriodResolver periodResolver;
    private final ReportingService reportingService;
    private final ExpenseRepository expenseRepository;
    private final UserTransaction userTransaction;
    private final ExpenseDetailsMapper expenseDetailsMapper;
    private final CollectionService collectionService;
    private final ExpenseCollectionsService expenseCollectionsService;

    /**
     * Creates the service.
     *
     * @param periodResolver       turns the period into two days
     * @param reportingService     adds up the matching expenses
     * @param expenseRepository    reads the expenses
     * @param userTransaction      runs the database work for one user
     * @param expenseDetailsMapper copies the rows into what is given
     * @param collectionService    checks that a collection of the filter is the user's
     * @param expenseCollectionsService reads the collections that the expenses are in
     *
     * Throws no exceptions.
     */
    ExpenseListService(PeriodResolver periodResolver, ReportingService reportingService,
            ExpenseRepository expenseRepository, UserTransaction userTransaction,
            ExpenseDetailsMapper expenseDetailsMapper, CollectionService collectionService,
            ExpenseCollectionsService expenseCollectionsService) {
        this.periodResolver = periodResolver;
        this.reportingService = reportingService;
        this.expenseRepository = expenseRepository;
        this.userTransaction = userTransaction;
        this.expenseDetailsMapper = expenseDetailsMapper;
        this.collectionService = collectionService;
        this.expenseCollectionsService = expenseCollectionsService;
    }

    /**
     * Gives one page of a user's expenses of a period, in all categories or in any of the named ones
     * (LIST-2), and only those whose description matches the search (LIST-6), with the totals of all that
     * match (LIST-3), in the order asked for (LIST-7). An order by date also gives the total of each day that
     * the page shows (LIST-5).
     *
     * @param userId  the user of the session
     * @param request what the caller sent
     * @return at most 30 expenses, newest expense date first (LIST-4) unless another order was asked for
     * @throws ApiException 404 {@code NOT_FOUND} if the collection is not the user's, and
     *                      400 {@code INVALID_REQUEST} if the period, a date, {@code back}, a category, the
     *                      search, the order or the cursor is refused. The text of the refusal repeats nothing.
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public ExpensePage list(UUID userId, ExpenseListRequest request) {
        DateRange range = periodResolver.resolve(request.period(), request.from(), request.to(),
                request.back());
        Set<Category> categories = categories(request.category());
        DescriptionSearch search = search(request.search());
        ExpenseSort sort = sort(request.sort());
        ExpenseCursor after = request.cursor() == null
                ? ExpenseCursor.before(sort, range) : ExpenseCursor.read(sort, request.cursor());
        UUID collectionId = collection(userId, request.collection());
        String collection = collectionId == null ? "" : collectionId.toString();

        // One more than a page, to tell whether anything follows it.
        List<String> codes = categories.stream().map(Category::name).toList();
        List<String> pageCodes = (categories.isEmpty() ? EnumSet.allOf(Category.class) : categories).stream()
                .map(Category::name).toList();
        List<Expense> found = userTransaction.execute(userId,
                () -> find(sort, userId, range, pageCodes, search, collection, after));
        List<Expense> page = found.size() > PAGE_SIZE ? found.subList(0, PAGE_SIZE) : found;
        String next = found.size() > PAGE_SIZE ? ExpenseCursor.of(sort, page.getLast()).text() : null;
        Totals totals = reportingService.totals(userId, range, codes, search, collectionId);
        // An order by amount mixes the dates, so it has no days.
        List<DayTotal> days = sort.byAmount() ? List.of() : reportingService.dayTotals(userId, range, codes,
                search, collectionId, page.stream().map(Expense::getExpenseDate).distinct().toList());
        Map<UUID, List<NamedCollection>> collections = userTransaction.execute(userId, () -> expenseCollectionsService
                .collectionsOf(userId, page.stream().map(Expense::getId).toList()));

        return new ExpensePage(range.from(), range.to(), totals,
                page.stream().map(expense -> expenseDetailsMapper.details(expense,
                        collections.getOrDefault(expense.getId(), List.of()))).toList(),
                days, next);
    }

    /**
     * Reads the expenses of a page, and one more if there is one, in the order asked for.
     *
     * @param sort       the order
     * @param userId     the user of the session
     * @param range      the period
     * @param categories the codes of the categories to take, at least one
     * @param search     the words that the description must hold
     * @param collection the ID of the collection whose expenses alone match, or empty for all
     * @param after      the place that the page starts after, of this order
     * @return at most one expense more than a page
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    private List<Expense> find(ExpenseSort sort, UUID userId, DateRange range, List<String> categories,
            DescriptionSearch search, String collection, ExpenseCursor after) {
        Limit limit = Limit.of(PAGE_SIZE + 1);
        return switch (sort) {
            case NEWEST -> expenseRepository.findPage(userId, range, categories, search, collection, after, limit);
            case OLDEST ->
                    expenseRepository.findPageOldestFirst(userId, range, categories, search, collection, after, limit);
            case AMOUNT_HIGH ->
                    expenseRepository.findPageHighestFirst(userId, range, categories, search, collection, after, limit);
            case AMOUNT_LOW ->
                    expenseRepository.findPageLowestFirst(userId, range, categories, search, collection, after, limit);
        };
    }

    /**
     * Reads the collection of the filter.
     *
     * @param userId the user of the session
     * @param values every value that was sent, or null
     * @return the ID of the collection, or null if none was sent
     * @throws ApiException 400 {@code INVALID_REQUEST} if it was sent twice, and 404 {@code NOT_FOUND} if
     *                      the user has no such collection (SEC-1)
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    private UUID collection(UUID userId, List<String> values) {
        if (values == null) {
            return null;
        }
        if (values.size() > 1) {
            throw refused("The collection may be sent once.");
        }
        return collectionService.get(userId, values.getFirst()).id();
    }

    /**
     * Reads the order, written exactly as its code.
     *
     * @param code what was sent, or null
     * @return the order, or {@link ExpenseSort#NEWEST} if none was sent
     * @throws ApiException 400 {@code INVALID_REQUEST} if it is not the code of an order, which two values
     *                      joined by a comma are not
     */
    private static ExpenseSort sort(String code) {
        if (code == null) {
            return ExpenseSort.NEWEST;
        }
        try {
            return ExpenseSort.valueOf(code);
        } catch (IllegalArgumentException unknown) {
            throw refused("Not a known order.");
        }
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
     * Reads the search, which may be sent once.
     *
     * @param values every value that was sent, or null
     * @return the words to search for, or {@link DescriptionSearch#NONE} if none was sent or it is blank
     * @throws ApiException 400 {@code INVALID_REQUEST} if it was sent twice, is longer than 200 characters
     *                      or has a character that the database cannot store
     */
    private static DescriptionSearch search(List<String> values) {
        if (values == null) {
            return DescriptionSearch.NONE;
        }
        if (values.size() > 1) {
            throw refused("The search may be sent once.");
        }
        String text = values.getFirst();
        if (text.codePointCount(0, text.length()) > LONGEST_SEARCH) {
            throw refused("The search must be at most 200 characters.");
        }
        if (text.codePoints().anyMatch(character -> character == 0
                || (character >= Character.MIN_SURROGATE && character <= Character.MAX_SURROGATE))) {
            throw refused("The search has a character that cannot be stored.");
        }
        return DescriptionSearch.of(text);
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
