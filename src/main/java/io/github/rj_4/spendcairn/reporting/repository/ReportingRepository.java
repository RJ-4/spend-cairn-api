package io.github.rj_4.spendcairn.reporting.repository;

import io.github.rj_4.spendcairn.reporting.model.DateRange;
import io.github.rj_4.spendcairn.reporting.model.Totals;
import java.util.Collection;
import java.util.UUID;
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
            FROM expense
            WHERE user_id = :userId AND expense_date BETWEEN :from AND :to
            """;

    private static final String TOTALS_OF_CATEGORIES = TOTALS + " AND category IN (:categories)";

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
     * @return the totals, each 0 if nothing matches
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    public Totals totals(UUID userId, DateRange range, Collection<String> categories) {
        JdbcClient.StatementSpec query = jdbcClient.sql(categories.isEmpty() ? TOTALS : TOTALS_OF_CATEGORIES)
                .param("userId", userId)
                .param("from", range.from())
                .param("to", range.to());
        // An empty list would give "IN ()", which is not SQL, so without categories there is no condition.
        if (!categories.isEmpty()) {
            query = query.param("categories", categories);
        }
        return query.query((row, number) -> new Totals(row.getBigDecimal(1), row.getBigDecimal(2),
                        row.getBigDecimal(3)))
                .single();
    }
}
