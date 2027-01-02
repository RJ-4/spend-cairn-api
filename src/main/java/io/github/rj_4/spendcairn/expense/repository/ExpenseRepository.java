package io.github.rj_4.spendcairn.expense.repository;

import io.github.rj_4.spendcairn.expense.entity.Expense;
import io.github.rj_4.spendcairn.expense.enums.Category;
import io.github.rj_4.spendcairn.expense.enums.CategorySource;
import io.github.rj_4.spendcairn.expense.model.ExpenseCursor;
import io.github.rj_4.spendcairn.expense.model.NewExpense;
import io.github.rj_4.spendcairn.reporting.model.DateRange;
import io.github.rj_4.spendcairn.reporting.model.DescriptionSearch;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * The expenses in the database. Call every method inside {@code UserTransaction.execute}: outside it,
 * row-level security shows no row and accepts none. Every query also names the user (SEC-1), so this
 * interface offers none of the methods by ID alone that {@code JpaRepository} would add.
 *
 * <p>Some queries read a record with expressions such as {@code :#{#expense.billAmount()}}. The compiler
 * does not check these names: the database tests do.
 */
public interface ExpenseRepository extends Repository<Expense, UUID> {

    /** What every page of the list starts with: the user's expenses that match. */
    String MATCHING = """
            SELECT * FROM expense
            WHERE user_id = :userId AND expense_date BETWEEN :#{#range.from()} AND :#{#range.to()}
                AND category IN (:categories) AND description ILIKE ALL (string_to_array(:#{#search.patterns()}, ' '))
                AND (:collection = '' OR id IN (SELECT expense_id FROM collection_expense
                    WHERE user_id = :userId AND collection_id = CAST(NULLIF(:collection, '') AS uuid)))
            """;

    /**
     * What follows a place among expenses in the order of newest first: an older date, or the same date and
     * added earlier, or also added at the same time and with a lower ID.
     */
    String AFTER_IN_NEWEST_FIRST = """
            (expense_date < :#{#after.date()}
                OR (expense_date = :#{#after.date()} AND (created_at < :#{#after.createdAt()}
                    OR (created_at = :#{#after.createdAt()} AND id < :#{#after.id()}))))
            """;

    /**
     * Finds one expense of a user.
     *
     * @param id     the ID of the expense
     * @param userId the user of the session
     * @return the expense, or nothing if the user has none with this ID
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    Optional<Expense> findByIdAndUserId(UUID id, UUID userId);

    /**
     * Finds the expenses of a user that follow one place in the list, newest first (LIST-2, LIST-4). The
     * order has the newest expense date first, then the one added last, then the higher ID, so that no two expenses
     * share a place. The place is given by those three values and not by a count, so that an expense
     * added or deleted meanwhile moves no other one between pages.
     *
     * @param userId     the user of the session
     * @param range      the first and last expense date, both included
     * @param categories the codes of the categories to take, at least one
     * @param search     the words that the description must hold (LIST-6)
     * @param collection the ID of the collection whose expenses alone match, or empty for all
     * @param after      the place, of an order by date
     * @param limit      the most expenses to give
     * @return the expenses after that place, newest first, without the one at the place
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    // "expenseDate <= the date of the place" follows from the condition on the place and changes no
    // result. It lets the index start at the page, so that a late page is not read past the earlier ones.
    // Native SQL, because JPQL cannot match one column against a list of patterns.
    @Query(value = MATCHING + """
                AND expense_date <= :#{#after.date()}
                AND""" + " " + AFTER_IN_NEWEST_FIRST + """
            ORDER BY expense_date DESC, created_at DESC, id DESC
            """, nativeQuery = true)
    List<Expense> findPage(UUID userId, DateRange range, Collection<String> categories, DescriptionSearch search,
            String collection, ExpenseCursor after, Limit limit);

    /**
     * Finds the expenses of a user that follow one place in the list, oldest first (LIST-7): the exact
     * reverse of {@link #findPage}.
     *
     * @param userId     the user of the session
     * @param range      the first and last expense date, both included
     * @param categories the codes of the categories to take, at least one
     * @param search     the words that the description must hold (LIST-6)
     * @param collection the ID of the collection whose expenses alone match, or empty for all
     * @param after      the place, of an order by date
     * @param limit      the most expenses to give
     * @return the expenses after that place, oldest first, without the one at the place
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    // "expenseDate >= the date of the place" changes no result and lets the index start at the page.
    @Query(value = MATCHING + """
                AND expense_date >= :#{#after.date()}
                AND (expense_date > :#{#after.date()}
                    OR (expense_date = :#{#after.date()} AND (created_at > :#{#after.createdAt()}
                        OR (created_at = :#{#after.createdAt()} AND id > :#{#after.id()}))))
            ORDER BY expense_date ASC, created_at ASC, id ASC
            """, nativeQuery = true)
    List<Expense> findPageOldestFirst(UUID userId, DateRange range, Collection<String> categories,
            DescriptionSearch search, String collection, ExpenseCursor after, Limit limit);

    /**
     * Finds the expenses of a user that follow one place in the list, highest own expense first (LIST-7).
     * Expenses of one amount are newest first, as in {@link #findPage}.
     *
     * @param userId     the user of the session
     * @param range      the first and last expense date, both included
     * @param categories the codes of the categories to take, at least one
     * @param search     the words that the description must hold (LIST-6)
     * @param collection the ID of the collection whose expenses alone match, or empty for all
     * @param after      the place, of an order by amount
     * @param limit      the most expenses to give
     * @return the expenses after that place, highest amount first, without the one at the place
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    @Query(value = MATCHING + """
                AND (my_expense_amount < :#{#after.amount()}
                    OR (my_expense_amount = :#{#after.amount()} AND""" + " " + AFTER_IN_NEWEST_FIRST + """
                ))
            ORDER BY my_expense_amount DESC, expense_date DESC, created_at DESC, id DESC
            """, nativeQuery = true)
    List<Expense> findPageHighestFirst(UUID userId, DateRange range, Collection<String> categories,
            DescriptionSearch search, String collection, ExpenseCursor after, Limit limit);

    /**
     * Finds the expenses of a user that follow one place in the list, lowest own expense first (LIST-7).
     * Expenses of one amount are newest first, as in {@link #findPage}.
     *
     * @param userId     the user of the session
     * @param range      the first and last expense date, both included
     * @param categories the codes of the categories to take, at least one
     * @param search     the words that the description must hold (LIST-6)
     * @param collection the ID of the collection whose expenses alone match, or empty for all
     * @param after      the place, of an order by amount
     * @param limit      the most expenses to give
     * @return the expenses after that place, lowest amount first, without the one at the place
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    @Query(value = MATCHING + """
                AND (my_expense_amount > :#{#after.amount()}
                    OR (my_expense_amount = :#{#after.amount()} AND""" + " " + AFTER_IN_NEWEST_FIRST + """
                ))
            ORDER BY my_expense_amount ASC, expense_date DESC, created_at DESC, id DESC
            """, nativeQuery = true)
    List<Expense> findPageLowestFirst(UUID userId, DateRange range, Collection<String> categories,
            DescriptionSearch search, String collection, ExpenseCursor after, Limit limit);

    /**
     * Adds an expense, unless one with this ID exists, of this user or of another. If a request that
     * adds the same ID is under way, it waits for that one to end.
     *
     * @param userId         the user of the session
     * @param expense        the checked values. Its category is not read, because it may be null.
     * @param category       the category to store
     * @param categorySource who chose it
     * @return 1 if the expense was added, 0 if the ID exists already
     * @throws org.springframework.dao.DataAccessException if the database refuses the row or cannot be
     *                                                     written
     */
    // Native SQL, because JPQL has no ON CONFLICT. It names no column, so that it covers every unique index:
    // naming id let two identical requests at the same moment fail on the index of (id, user_id).
    @Modifying
    @Query(value = """
            INSERT INTO expense (id, user_id, expense_date, description, notes, payment_mode, bill_amount,
                                 paid_amount, expected_back_amount, repayment_status, category, category_source)
            VALUES (:#{#expense.id()}, :userId, :#{#expense.date()}, :#{#expense.description()},
                    :#{#expense.notes()}, :#{#expense.paymentMode().name()}, :#{#expense.billAmount()},
                    :#{#expense.paidAmount()}, :#{#expense.expectedBackAmount()},
                    :#{#expense.repaymentStatus()?.name()}, :#{#category.name()}, :#{#categorySource.name()})
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(UUID userId, NewExpense expense, Category category, CategorySource categorySource);

    /**
     * Writes an edit of an expense of a user, if it still has the version that the edit started from
     * (EXP-7): the version goes up by 1 and the time of the change is set. If another transaction is
     * changing the row, it waits for that one to end and then compares the version it left. It does not
     * write the category, which the AI may have filled in meanwhile without raising the version.
     *
     * @param userId  the user of the session
     * @param version the version the edit started from
     * @param expense the ID of the expense and its checked values after the edit. Its category is not
     *                read.
     * @return 1 if the expense was changed, 0 if the user has none with this ID and version
     * @throws org.springframework.dao.DataAccessException if the database refuses the values or cannot be
     *                                                     written
     */
    // Cleared, so that a read afterwards gives the row as it is now and not as it was read before.
    @Modifying(clearAutomatically = true)
    @Query("""
            update Expense e
            set e.expenseDate = :#{#expense.date()}, e.description = :#{#expense.description()},
                e.notes = :#{#expense.notes()}, e.paymentMode = :#{#expense.paymentMode()},
                e.billAmount = :#{#expense.billAmount()}, e.paidAmount = :#{#expense.paidAmount()},
                e.expectedBackAmount = :#{#expense.expectedBackAmount()},
                e.repaymentStatus = :#{#expense.repaymentStatus()},
                e.version = e.version + 1, e.updatedAt = instant
            where e.id = :#{#expense.id()} and e.userId = :userId and e.version = :version
            """)
    int updateIfVersion(UUID userId, int version, NewExpense expense);

    /**
     * Writes the category of an expense of a user and who chose it. It leaves the version as it is.
     *
     * @param id             the ID of the expense
     * @param userId         the user of the session
     * @param category       the category
     * @param categorySource who chose it
     * @return 1 if the expense was changed, 0 if the user has none with this ID
     * @throws org.springframework.dao.DataAccessException if the database cannot be written
     */
    @Modifying(clearAutomatically = true)
    @Query("""
            update Expense e set e.category = :category, e.categorySource = :categorySource
            where e.id = :id and e.userId = :userId
            """)
    int updateCategory(UUID id, UUID userId, Category category, CategorySource categorySource);

    /**
     * Removes an expense of a user for good (EXP-8).
     *
     * @param id     the ID of the expense
     * @param userId the user of the session
     * @return 1 if the expense was removed, 0 if the user has none with this ID
     * @throws org.springframework.dao.DataAccessException if the database cannot be written
     */
    @Modifying
    @Query("delete from Expense e where e.id = :id and e.userId = :userId")
    int deleteByIdAndUserId(UUID id, UUID userId);
}
