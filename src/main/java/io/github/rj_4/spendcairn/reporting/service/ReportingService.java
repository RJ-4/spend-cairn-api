package io.github.rj_4.spendcairn.reporting.service;

import io.github.rj_4.spendcairn.common.UserTransaction;
import io.github.rj_4.spendcairn.reporting.model.Breakdown;
import io.github.rj_4.spendcairn.reporting.model.BreakdownView;
import io.github.rj_4.spendcairn.reporting.model.CategoryAmount;
import io.github.rj_4.spendcairn.reporting.model.CategoryChange;
import io.github.rj_4.spendcairn.reporting.model.CategoryShare;
import io.github.rj_4.spendcairn.reporting.model.CategoryTotals;
import io.github.rj_4.spendcairn.reporting.model.CollectionCategoryTotals;
import io.github.rj_4.spendcairn.reporting.model.CollectionCount;
import io.github.rj_4.spendcairn.reporting.model.CollectionSummary;
import io.github.rj_4.spendcairn.reporting.model.CollectionsInPeriod;
import io.github.rj_4.spendcairn.reporting.model.Comparison;
import io.github.rj_4.spendcairn.reporting.model.ComparisonDates;
import io.github.rj_4.spendcairn.reporting.model.ComparisonView;
import io.github.rj_4.spendcairn.reporting.model.DateRange;
import io.github.rj_4.spendcairn.reporting.model.DayAmounts;
import io.github.rj_4.spendcairn.reporting.model.DayTotal;
import io.github.rj_4.spendcairn.reporting.model.DescriptionSearch;
import io.github.rj_4.spendcairn.reporting.model.MonthAmounts;
import io.github.rj_4.spendcairn.reporting.model.Summary;
import io.github.rj_4.spendcairn.reporting.model.Totals;
import io.github.rj_4.spendcairn.reporting.model.Trend;
import io.github.rj_4.spendcairn.reporting.model.ViewAmounts;
import io.github.rj_4.spendcairn.reporting.repository.ReportingRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/**
 * The only code that adds up expenses (design section 6), so that every screen shows the same totals
 * (MON-10).
 */
@Service
public class ReportingService {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final ReportingRepository reportingRepository;
    private final UserTransaction userTransaction;

    /**
     * Creates the service.
     *
     * @param reportingRepository adds up the expenses in the database
     * @param userTransaction     runs the database work for one user
     *
     * Throws no exceptions.
     */
    ReportingService(ReportingRepository reportingRepository, UserTransaction userTransaction) {
        this.reportingRepository = reportingRepository;
        this.userTransaction = userTransaction;
    }

    /**
     * Adds up all expenses of a user in a period (LIST-3). It runs in a transaction of its own, so do not
     * call it inside another one.
     *
     * @param userId     the user of the session
     * @param range      the days whose expenses count, by their expense date (MON-7)
     * @param categories the codes of the categories whose expenses count, or none for all of them
     * @param search     the words that their descriptions must hold (LIST-6)
     * @param collectionId the collection whose expenses alone count, or null for all
     * @return the totals, each 0 if nothing matches
     * @throws IllegalStateException                                if a transaction is already active
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public Totals totals(UUID userId, DateRange range, Collection<String> categories, DescriptionSearch search,
            UUID collectionId) {
        return userTransaction.execute(userId,
                () -> reportingRepository.totals(userId, range, categories, search, collectionId));
    }

    /**
     * Counts and adds up the expenses of a collection of a user, of all dates (COL-11).
     *
     * @param userId       the user
     * @param collectionId a collection of the user
     * @return the number and the sum, both 0 without expenses
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public CollectionCount collectionCount(UUID userId, UUID collectionId) {
        return userTransaction.execute(userId, () -> reportingRepository.collectionCount(userId, collectionId));
    }

    /**
     * Adds up every collection of a user that has an expense, of all dates and of a period, and reads the
     * years that any of them has (COL-6, COL-8).
     *
     * @param userId the user
     * @param range  the period
     * @return the amounts and the years
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public CollectionsInPeriod collectionsInPeriod(UUID userId, DateRange range) {
        return userTransaction.execute(userId,
                () -> new CollectionsInPeriod(reportingRepository.collectionAmounts(userId, range),
                        reportingRepository.collectionYears(userId)));
    }

    /**
     * Adds up one collection of a user, of all dates (COL-10). One statement reads it, so that its parts
     * agree.
     *
     * @param userId       the user
     * @param collectionId a collection of the user
     * @return the count, the dates, the totals and the own expense of each category
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public CollectionSummary collectionSummary(UUID userId, UUID collectionId) {
        List<CollectionCategoryTotals> categories = userTransaction.execute(userId,
                () -> reportingRepository.collectionCategories(userId, collectionId));
        List<CategoryTotals> totals = categories.stream()
                .map(category -> new CategoryTotals(category.category(), category.totals()))
                .toList();
        return new CollectionSummary(
                categories.stream().mapToLong(CollectionCategoryTotals::expenseCount).sum(),
                categories.stream().map(CollectionCategoryTotals::firstDate).min(Comparator.naturalOrder())
                        .orElse(null),
                categories.stream().map(CollectionCategoryTotals::lastDate).max(Comparator.naturalOrder())
                        .orElse(null),
                new Totals(sum(totals, Totals::myExpenseAmount), sum(totals, Totals::totalPaidAmount),
                        sum(totals, Totals::pendingBackAmount)),
                largestFirst(totals, Totals::myExpenseAmount));
    }

    /**
     * Counts all expenses of a user, of every date, for the profile. It runs in a transaction of its own,
     * so do not call it inside another one.
     *
     * @param userId the user of the session
     * @return the number, 0 if there is none
     * @throws IllegalStateException                                if a transaction is already active
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public long expenseCount(UUID userId) {
        return userTransaction.execute(userId, () -> reportingRepository.expenseCount(userId));
    }

    /**
     * Gives what the home screen shows of a period: the totals, and the amount of each category in both
     * views (HOME-2, HOME-3, HOME-4). It runs in a transaction of its own, so do not call it inside
     * another one.
     *
     * @param userId the user of the session
     * @param range  the days whose expenses count, by their expense date (MON-7)
     * @return the summary. Its category lists have the largest amount first, then by code from A to Z,
     *         and leave out amounts of 0.
     * @throws IllegalStateException                                if a transaction is already active
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public Summary summary(UUID userId, DateRange range) {
        List<CategoryTotals> categories = userTransaction.execute(userId,
                () -> reportingRepository.categoryTotals(userId, range));
        Totals totals = new Totals(sum(categories, Totals::myExpenseAmount), sum(categories, Totals::totalPaidAmount),
                sum(categories, Totals::pendingBackAmount));
        return new Summary(range.from(), range.to(), !categories.isEmpty(), totals,
                largestFirst(categories, Totals::myExpenseAmount),
                largestFirst(categories, Totals::totalPaidAmount));
    }

    /**
     * Gives the amount and percentage of each category in a period, in both views (ANA-1, ANA-6). It runs
     * in a transaction of its own, so do not call it inside another one.
     *
     * @param userId the user of the session
     * @param range  the days whose expenses count, by their expense date (MON-7)
     * @return the breakdown. The categories of each view are those of {@link #summary}, in its order.
     * @throws IllegalStateException                                if a transaction is already active
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public Breakdown breakdown(UUID userId, DateRange range) {
        List<CategoryTotals> categories = userTransaction.execute(userId,
                () -> reportingRepository.categoryTotals(userId, range));
        return new Breakdown(range.from(), range.to(), !categories.isEmpty(),
                view(categories, Totals::myExpenseAmount), view(categories, Totals::totalPaidAmount));
    }

    /**
     * Compares two months, overall and per category, in both views (ANA-3, ANA-5, ANA-6). It runs in a
     * transaction of its own, so do not call it inside another one.
     *
     * @param userId the user of the session
     * @param dates  the two months, and the days of each that count, by their expense date (MON-7)
     * @return the comparison, with its totals and categories also if the other days have no expense
     * @throws IllegalStateException                                if a transaction is already active
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public Comparison comparison(UUID userId, ComparisonDates dates) {
        return userTransaction.execute(userId, () -> {
            List<CategoryTotals> categories = reportingRepository.categoryTotals(userId, dates.range());
            List<CategoryTotals> earlier = reportingRepository.categoryTotals(userId, dates.withRange());
            List<YearMonth> otherYears = reportingRepository
                    .earlierYearsWithMonth(userId, dates.range().from()).stream()
                    .map(year -> YearMonth.of(year, dates.month().getMonth()))
                    .toList();
            return new Comparison(dates.month(), dates.with(), dates.range().from(), dates.range().to(),
                    dates.withRange().from(), dates.withRange().to(), !earlier.isEmpty(), otherYears,
                    comparisonView(categories, earlier, Totals::myExpenseAmount),
                    comparisonView(categories, earlier, Totals::totalPaidAmount));
        });
    }

    /**
     * Makes one view of the comparison.
     *
     * @param categories the totals of each category of the shown month
     * @param earlier    those of the other month
     * @param amount     which amount the view shows
     * @return the totals and their change, and the same for each category whose amount is not 0 in one of
     *         the months: largest amount first, then largest amount of the other month, then by code
     *
     * Throws no exceptions.
     */
    private static ComparisonView comparisonView(List<CategoryTotals> categories, List<CategoryTotals> earlier,
            Function<Totals, BigDecimal> amount) {
        Map<String, BigDecimal> amounts = byCategory(categories, amount);
        Map<String, BigDecimal> withAmounts = byCategory(earlier, amount);
        List<CategoryChange> changes = Stream.concat(amounts.keySet().stream(), withAmounts.keySet().stream())
                .distinct()
                .map(category -> {
                    BigDecimal now = amounts.getOrDefault(category, BigDecimal.ZERO);
                    BigDecimal before = withAmounts.getOrDefault(category, BigDecimal.ZERO);
                    return new CategoryChange(category, now, before, now.subtract(before),
                            percentageChange(now, before));
                })
                .sorted(Comparator.comparing(CategoryChange::amount)
                        .thenComparing(CategoryChange::withAmount)
                        .reversed()
                        .thenComparing(CategoryChange::category))
                .toList();
        BigDecimal total = sum(categories, amount);
        BigDecimal withTotal = sum(earlier, amount);
        return new ComparisonView(total, withTotal, total.subtract(withTotal),
                percentageChange(total, withTotal), changes);
    }

    /**
     * Gives the amount of each category in one view.
     *
     * @param categories the totals of each category
     * @param amount     which amount the view shows
     * @return the amount by category code, without amounts of 0
     *
     * Throws no exceptions.
     */
    private static Map<String, BigDecimal> byCategory(List<CategoryTotals> categories,
            Function<Totals, BigDecimal> amount) {
        return largestFirst(categories, amount).stream()
                .collect(Collectors.toMap(CategoryAmount::category, CategoryAmount::amount));
    }

    /**
     * Gives the change between two amounts as a percentage of the earlier one.
     *
     * @param amount     the later amount
     * @param withAmount the earlier one
     * @return the percentage, rounded half up to 1 decimal, or null if the earlier amount is 0 (ANA-5)
     *
     * Throws no exceptions.
     */
    private static BigDecimal percentageChange(BigDecimal amount, BigDecimal withAmount) {
        return withAmount.signum() == 0 ? null
                : amount.subtract(withAmount).multiply(HUNDRED).divide(withAmount, 1, RoundingMode.HALF_UP);
    }

    /**
     * Gives what was spent on each day of a month and in each month of its year, with the totals, in both
     * views (ANA-2, ANA-6). It runs in a transaction of its own, so do not call it inside another one.
     *
     * @param userId the user of the session
     * @param month  the days of the chosen month, within {@code year}
     * @param year   the days of its year, from 1 January
     * @return the trend, with 0 for each day and month without an expense
     * @throws IllegalStateException                                if a transaction is already active
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public Trend trend(UUID userId, DateRange month, DateRange year) {
        Map<LocalDate, DayAmounts> spent = userTransaction
                .execute(userId, () -> reportingRepository.dailyAmounts(userId, year))
                .stream().collect(Collectors.toMap(DayAmounts::date, Function.identity()));
        List<DayAmounts> days = month.from().datesUntil(month.to().plusDays(1))
                .map(date -> spent.getOrDefault(date, new DayAmounts(date, BigDecimal.ZERO, BigDecimal.ZERO)))
                .toList();
        List<MonthAmounts> months = Stream
                .iterate(YearMonth.from(year.from()), next -> !next.isAfter(YearMonth.from(year.to())),
                        next -> next.plusMonths(1))
                .map(each -> monthAmounts(each, spent.values()))
                .toList();
        return new Trend(YearMonth.from(month.from()), month.from(), month.to(), days, viewTotals(days), months,
                viewTotals(spent.values()));
    }

    /**
     * Adds up one month of the trend.
     *
     * @param month the month
     * @param days  what was spent on the days of its year
     * @return what was spent in the month, 0 if nothing
     *
     * Throws no exceptions.
     */
    private static MonthAmounts monthAmounts(YearMonth month, Collection<DayAmounts> days) {
        ViewAmounts totals = viewTotals(days.stream().filter(day -> YearMonth.from(day.date()).equals(month))
                .toList());
        return new MonthAmounts(month, totals.myExpenseAmount(), totals.totalPaidAmount());
    }

    /**
     * Adds up days in both views.
     *
     * @param days the days
     * @return the totals, each 0 if there is no day
     *
     * Throws no exceptions.
     */
    private static ViewAmounts viewTotals(Collection<DayAmounts> days) {
        return new ViewAmounts(days.stream().map(DayAmounts::myExpenseAmount).reduce(BigDecimal.ZERO, BigDecimal::add),
                days.stream().map(DayAmounts::totalPaidAmount).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    /**
     * Makes one view of the breakdown. Each percentage is rounded on its own, so they may not add up to
     * exactly 100 (ANA-1).
     *
     * @param categories the totals of each category
     * @param amount     which amount the view shows
     * @return the total, and each category whose amount is not 0 with its share of it, rounded half up
     *         to 1 decimal. With a total of 0 there is no such category, so nothing is divided by 0.
     *
     * Throws no exceptions.
     */
    private static BreakdownView view(List<CategoryTotals> categories, Function<Totals, BigDecimal> amount) {
        BigDecimal total = sum(categories, amount);
        List<CategoryShare> shares = largestFirst(categories, amount).stream()
                .map(category -> new CategoryShare(category.category(), category.amount(),
                        category.amount().multiply(HUNDRED).divide(total, 1, RoundingMode.HALF_UP)))
                .toList();
        return new BreakdownView(total, shares);
    }

    /**
     * Adds up one amount over the categories.
     *
     * @param categories the totals of each category
     * @param amount     which amount
     * @return the sum, 0 if there is no category
     *
     * Throws no exceptions.
     */
    private static BigDecimal sum(List<CategoryTotals> categories, Function<Totals, BigDecimal> amount) {
        return categories.stream().map(category -> amount.apply(category.totals()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Gives the categories of one view, as the home screen lists them (HOME-4).
     *
     * @param categories the totals of each category
     * @param amount     which amount the view shows
     * @return the categories whose amount is not 0, largest first, equal ones by code from A to Z
     *
     * Throws no exceptions.
     */
    private static List<CategoryAmount> largestFirst(List<CategoryTotals> categories,
            Function<Totals, BigDecimal> amount) {
        return categories.stream()
                .map(category -> new CategoryAmount(category.category(), amount.apply(category.totals())))
                .filter(category -> category.amount().signum() != 0)
                .sorted(Comparator.comparing(CategoryAmount::amount).reversed()
                        .thenComparing(CategoryAmount::category))
                .toList();
    }

    /**
     * Adds up the expenses of a user on each of the named days (LIST-5), with the same period,
     * categories and search as {@link #totals}. A day's total is that of all its matching expenses, also of those that
     * the caller does not show. It runs in a transaction of its own, so do not call it inside another one.
     *
     * @param userId     the user of the session
     * @param range      the days whose expenses count, by their expense date (MON-7)
     * @param categories the codes of the categories whose expenses count, or none for all of them
     * @param search     the words that their descriptions must hold (LIST-6)
     * @param dates      the days to add up
     * @param collectionId the collection whose expenses alone count, or null for all
     * @return one total for each named day that has a matching expense, newest day first
     * @throws IllegalStateException                                if a transaction is already active
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public List<DayTotal> dayTotals(UUID userId, DateRange range, Collection<String> categories,
            DescriptionSearch search, UUID collectionId, Collection<LocalDate> dates) {
        return userTransaction.execute(userId,
                () -> reportingRepository.dayTotals(userId, range, categories, search, collectionId, dates));
    }
}
