package io.github.rj_4.spendcairn.reporting.repository;

import io.github.rj_4.spendcairn.reporting.model.CategoryTotals;
import io.github.rj_4.spendcairn.reporting.model.CollectionAmounts;
import io.github.rj_4.spendcairn.reporting.model.CollectionCategoryTotals;
import io.github.rj_4.spendcairn.reporting.model.CollectionCount;
import io.github.rj_4.spendcairn.reporting.model.DateRange;
import io.github.rj_4.spendcairn.reporting.model.DayAmounts;
import io.github.rj_4.spendcairn.reporting.model.DayTotal;
import io.github.rj_4.spendcairn.reporting.model.DescriptionSearch;
import io.github.rj_4.spendcairn.reporting.model.Totals;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The reports of the expenses, in SQL (decision 0011). Call every method inside
 * {@code UserTransaction.execute}: outside it, row-level security shows no row. Every query also names
 * the user (SEC-1). The sums take the generated columns, so no formula of MON-5 or MON-6 is written here.
 */
@Repository
public class ReportingRepository {

    private static final String TOTALS = """
            SELECT coalesce(sum(my_expense_amount), 0), coalesce(sum(paid_amount), 0),
                   coalesce(sum(pending_back_amount), 0)
            """;

    private static final String CATEGORY_TOTALS = """
            SELECT category, sum(my_expense_amount), sum(paid_amount), sum(pending_back_amount)
            """;

    /** How many expenses a user has, on any date. */
    private static final String COUNT = "SELECT count(*) FROM expense WHERE user_id = :userId";

    /** The years before a day in which the month of that day has an expense. */
    private static final String EARLIER_YEARS_WITH_MONTH = """
            SELECT DISTINCT CAST(extract(YEAR FROM expense_date) AS integer)
            FROM expense
            WHERE user_id = :userId AND expense_date < :monthStart
                AND extract(MONTH FROM expense_date) = :month
            ORDER BY 1 DESC
            """;

    private static final String BY_CATEGORY = "GROUP BY category";

    private static final String DAY_TOTALS = """
            SELECT expense_date, sum(my_expense_amount)
            """;

    private static final String DAILY_AMOUNTS = """
            SELECT expense_date, sum(my_expense_amount), sum(paid_amount)
            """;

    private static final String BY_DAY = "GROUP BY expense_date";

    /** Which expenses count: the same for every report, so that their sums agree (MON-10). */
    private static final String MATCHING = """
            FROM expense
            WHERE user_id = :userId AND expense_date BETWEEN :from AND :to
                AND description ILIKE ALL (string_to_array(:patterns, ' '))
            """;

    private static final String OF_CATEGORIES = " AND category IN (:categories)";

    private static final String OF_COLLECTION = " AND id IN (SELECT expense_id FROM collection_expense"
            + " WHERE user_id = :userId AND collection_id = :collectionId)";

    private static final String COLLECTION_COUNT = "SELECT count(*), coalesce(sum(my_expense_amount), 0)"
            + " FROM expense WHERE user_id = :userId" + OF_COLLECTION;

    private static final String OF_DATES_BY_DAY = """
             AND expense_date IN (:dates)
            GROUP BY expense_date
            ORDER BY expense_date DESC
            """;

    private static final String OF_ALL_COLLECTIONS = """
            SELECT m.collection_id, count(*), min(e.expense_date), max(e.expense_date), sum(e.my_expense_amount),
                   count(*) FILTER (WHERE e.expense_date BETWEEN :from AND :to),
                   coalesce(sum(e.my_expense_amount) FILTER (WHERE e.expense_date BETWEEN :from AND :to), 0)
            FROM collection_expense m JOIN expense e ON e.id = m.expense_id
            WHERE m.user_id = :userId AND e.user_id = :userId
            GROUP BY m.collection_id
            """;

    private static final String COLLECTION_YEARS = """
            SELECT DISTINCT CAST(extract(YEAR FROM e.expense_date) AS integer)
            FROM collection_expense m JOIN expense e ON e.id = m.expense_id
            WHERE m.user_id = :userId AND e.user_id = :userId
            ORDER BY 1 DESC
            """;

    private static final String COLLECTION_CATEGORIES = """
            SELECT category, count(*), min(expense_date), max(expense_date), sum(my_expense_amount),
                   sum(paid_amount), sum(pending_back_amount)
            FROM expense
            WHERE user_id = :userId""" + OF_COLLECTION + " GROUP BY category";

    private final JdbcClient jdbcClient;

    /**
     * Creates the repository.
     *
     * @param jdbcClient runs the queries, on the connection of the running transaction
     *
     * Throws no exceptions.
     */
    ReportingRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /**
     * Adds up all expenses of a user in a period.
     *
     * @param userId     the user of the session
     * @param range      the first and last expense date, both included
     * @param categories the codes of the categories to count, or none for all of them
     * @param search     the words that their descriptions must hold
     * @param collectionId the collection whose expenses alone match, or null for all
     * @return the totals, each 0 if nothing matches
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    public Totals totals(UUID userId, DateRange range, Collection<String> categories, DescriptionSearch search,
            UUID collectionId) {
        return matching(TOTALS, "", userId, range, categories, search, collectionId)
                .query((row, number) -> new Totals(row.getBigDecimal(1), row.getBigDecimal(2),
                        row.getBigDecimal(3)))
                .single();
    }

    /**
     * Counts and adds up the expenses of a collection of a user.
     *
     * @param userId       the user
     * @param collectionId the collection
     * @return the number and the sum of my expense, 0 without expenses
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    public CollectionCount collectionCount(UUID userId, UUID collectionId) {
        return jdbcClient.sql(COLLECTION_COUNT)
                .param("userId", userId)
                .param("collectionId", collectionId)
                .query((row, number) -> new CollectionCount(row.getLong(1), row.getBigDecimal(2)))
                .single();
    }

    /**
     * Adds up every collection of a user that has an expense, of all dates and of a period.
     *
     * @param userId the user
     * @param range  the period
     * @return the amounts by the ID of the collection
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    public Map<UUID, CollectionAmounts> collectionAmounts(UUID userId, DateRange range) {
        return jdbcClient.sql(OF_ALL_COLLECTIONS)
                .param("userId", userId)
                .param("from", range.from())
                .param("to", range.to())
                .query((row, number) -> Map.entry(row.getObject(1, UUID.class),
                        new CollectionAmounts(row.getLong(2), row.getObject(3, LocalDate.class),
                                row.getObject(4, LocalDate.class), row.getBigDecimal(5), row.getLong(6),
                                row.getBigDecimal(7))))
                .list().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /**
     * Reads the years that have an expense in any collection of a user.
     *
     * @param userId the user
     * @return the years, newest first
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    public List<Integer> collectionYears(UUID userId) {
        return jdbcClient.sql(COLLECTION_YEARS).param("userId", userId).query(Integer.class).list();
    }

    /**
     * Adds up the expenses of one collection of a user, by category.
     *
     * @param userId       the user
     * @param collectionId the collection
     * @return one entry for each category with an expense in it, in no order
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    public List<CollectionCategoryTotals> collectionCategories(UUID userId, UUID collectionId) {
        return jdbcClient.sql(COLLECTION_CATEGORIES)
                .param("userId", userId)
                .param("collectionId", collectionId)
                .query((row, number) -> new CollectionCategoryTotals(row.getString(1), row.getLong(2),
                        row.getObject(3, LocalDate.class), row.getObject(4, LocalDate.class),
                        new Totals(row.getBigDecimal(5), row.getBigDecimal(6), row.getBigDecimal(7))))
                .list();
    }

    /**
     * Counts all expenses of a user, of every date.
     *
     * @param userId the user of the session
     * @return the number, 0 if there is none
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    public long expenseCount(UUID userId) {
        return jdbcClient.sql(COUNT).param("userId", userId).query(Long.class).single();
    }

    /**
     * Adds up the expenses of a user in each category of a period, in one statement, so that all the sums
     * are of the same moment.
     *
     * @param userId the user of the session
     * @param range  the first and last expense date, both included
     * @return one entry for each category that has an expense, in no particular order
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    public List<CategoryTotals> categoryTotals(UUID userId, DateRange range) {
        return matching(CATEGORY_TOTALS, BY_CATEGORY, userId, range, List.of(), DescriptionSearch.NONE, null)
                .query((row, number) -> new CategoryTotals(row.getString(1),
                        new Totals(row.getBigDecimal(2), row.getBigDecimal(3), row.getBigDecimal(4))))
                .list();
    }

    /**
     * Gives the earlier years in which a user has an expense in the same month, for the comparison (ANA-3).
     *
     * @param userId     the user of the session
     * @param monthStart the first day of a month
     * @return the years before that month with an expense on any day of the same month, newest first
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    public List<Integer> earlierYearsWithMonth(UUID userId, LocalDate monthStart) {
        return jdbcClient.sql(EARLIER_YEARS_WITH_MONTH)
                .param("userId", userId)
                .param("monthStart", monthStart)
                .param("month", monthStart.getMonthValue())
                .query(Integer.class)
                .list();
    }

    /**
     * Adds up the expenses of a user on each day of a period, in one statement, so that all the sums are
     * of the same moment (ANA-2).
     *
     * @param userId the user of the session
     * @param range  the first and last expense date, both included
     * @return one entry for each day that has an expense, in no particular order
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    public List<DayAmounts> dailyAmounts(UUID userId, DateRange range) {
        return matching(DAILY_AMOUNTS, BY_DAY, userId, range, List.of(), DescriptionSearch.NONE, null)
                .query((row, number) -> new DayAmounts(row.getObject(1, LocalDate.class), row.getBigDecimal(2),
                        row.getBigDecimal(3)))
                .list();
    }

    /**
     * Adds up the expenses of a user on each of the named days of a period (LIST-5).
     *
     * @param userId     the user of the session
     * @param range      the first and last expense date, both included
     * @param categories the codes of the categories to count, or none for all of them
     * @param search     the words that their descriptions must hold
     * @param dates      the days to add up
     * @param collectionId the collection whose expenses alone match, or null for all
     * @return one total for each named day that has a matching expense, newest day first
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    public List<DayTotal> dayTotals(UUID userId, DateRange range, Collection<String> categories,
            DescriptionSearch search, UUID collectionId, Collection<LocalDate> dates) {
        // An empty list would give "IN ()", which is not SQL, and no day has a total.
        if (dates.isEmpty()) {
            return List.of();
        }
        return matching(DAY_TOTALS, OF_DATES_BY_DAY, userId, range, categories, search, collectionId)
                .param("dates", dates)
                .query((row, number) -> new DayTotal(row.getObject(1, LocalDate.class), row.getBigDecimal(2)))
                .list();
    }

    /**
     * Prepares a query over the expenses of a user that match a period, categories and a search.
     *
     * @param select     what the query gives, a constant of this class
     * @param rest       what follows the conditions, a constant of this class or nothing
     * @param userId     the user of the session
     * @param range      the first and last expense date, both included
     * @param categories the codes of the categories to count, or none for all of them
     * @param search     the words that their descriptions must hold
     * @param collectionId the collection whose expenses alone match, or null for all
     * @return the query, with the parameters of the conditions filled in
     *
     * Throws no exceptions.
     */
    private JdbcClient.StatementSpec matching(String select, String rest, UUID userId, DateRange range,
            Collection<String> categories, DescriptionSearch search, UUID collectionId) {
        // An empty list would give "IN ()", which is not SQL, so without categories there is no condition.
        String ofCategories = categories.isEmpty() ? "" : OF_CATEGORIES;
        String ofCollection = collectionId == null ? "" : OF_COLLECTION;
        JdbcClient.StatementSpec query = jdbcClient.sql(select + MATCHING + ofCategories + ofCollection + rest)
                .param("userId", userId)
                .param("from", range.from())
                .param("to", range.to())
                .param("patterns", search.patterns());
        if (collectionId != null) {
            query = query.param("collectionId", collectionId);
        }
        return categories.isEmpty() ? query : query.param("categories", categories);
    }
}
