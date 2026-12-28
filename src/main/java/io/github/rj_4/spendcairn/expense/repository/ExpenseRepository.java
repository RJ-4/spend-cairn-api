package io.github.rj_4.spendcairn.expense.repository;

import io.github.rj_4.spendcairn.expense.entity.Expense;
import io.github.rj_4.spendcairn.expense.enums.Category;
import io.github.rj_4.spendcairn.expense.enums.CategorySource;
import io.github.rj_4.spendcairn.expense.enums.PaymentMode;
import io.github.rj_4.spendcairn.expense.enums.RepaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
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
 */
public interface ExpenseRepository extends Repository<Expense, UUID> {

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
     * Finds the expenses of a user that follow one place in the list (LIST-2, LIST-4). The list has the
     * newest expense date first, then the one added last, then the higher ID, so that no two expenses
     * share a place. The place is given by those three values and not by a count, so that an expense
     * added or deleted meanwhile moves no other one between pages.
     *
     * @param userId         the user of the session
     * @param from           the first expense date, included
     * @param to             the last expense date, included
     * @param categories     the categories to take, at least one
     * @param afterDate      the expense date of the place
     * @param afterCreatedAt when the expense of that place was added
     * @param afterId        the ID of the expense of that place
     * @param limit          the most expenses to give
     * @return the expenses after that place, in the order of the list, without the one at the place
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    @Query("""
            select e from Expense e
            where e.userId = :userId and e.expenseDate between :from and :to and e.category in :categories
                and (e.expenseDate < :afterDate
                    or (e.expenseDate = :afterDate and (e.createdAt < :afterCreatedAt
                        or (e.createdAt = :afterCreatedAt and e.id < :afterId))))
            order by e.expenseDate desc, e.createdAt desc, e.id desc
            """)
    List<Expense> findPage(UUID userId, LocalDate from, LocalDate to, Collection<Category> categories,
            LocalDate afterDate, Instant afterCreatedAt, UUID afterId, Limit limit);

    /**
     * Adds an expense, unless one with this ID exists, of this user or of another. If a request that
     * adds the same ID is under way, it waits for that one to end.
     *
     * @param id                 the ID that the app made
     * @param userId             the user of the session
     * @param expenseDate        the expense date
     * @param description        what the money was for
     * @param notes              further text, or null
     * @param paymentMode        the code of the payment mode
     * @param billAmount         the amount of the bill
     * @param paidAmount         the amount paid
     * @param expectedBackAmount the amount expected back
     * @param repaymentStatus    the code of the repayment status, or null
     * @param category           the code of the category
     * @param categorySource     the code of who chose the category
     * @return 1 if the expense was added, 0 if the ID exists already
     * @throws org.springframework.dao.DataAccessException if the database refuses the row or cannot be
     *                                                     written
     */
    // Native SQL, because JPQL has no ON CONFLICT.
    @Modifying
    @Query(value = """
            INSERT INTO expense (id, user_id, expense_date, description, notes, payment_mode, bill_amount,
                                 paid_amount, expected_back_amount, repayment_status, category, category_source)
            VALUES (:id, :userId, :expenseDate, :description, :notes, :paymentMode, :billAmount,
                    :paidAmount, :expectedBackAmount, :repaymentStatus, :category, :categorySource)
            ON CONFLICT (id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(UUID id, UUID userId, LocalDate expenseDate, String description, String notes,
            String paymentMode, BigDecimal billAmount, BigDecimal paidAmount, BigDecimal expectedBackAmount,
            String repaymentStatus, String category, String categorySource);

    /**
     * Writes an edit of an expense of a user, if it still has the version that the edit started from
     * (EXP-7): the version goes up by 1 and the time of the change is set. If another transaction is
     * changing the row, it waits for that one to end and then compares the version it left. It does not
     * write the category, which the AI may have filled in meanwhile without raising the version.
     *
     * @param id                 the ID of the expense
     * @param userId             the user of the session
     * @param version            the version the edit started from
     * @param expenseDate        the expense date
     * @param description        what the money was for
     * @param notes              further text, or null
     * @param paymentMode        how it was paid
     * @param billAmount         the amount of the bill
     * @param paidAmount         the amount paid
     * @param expectedBackAmount the amount expected back
     * @param repaymentStatus    where that amount stands, or null
     * @return 1 if the expense was changed, 0 if the user has none with this ID and version
     * @throws org.springframework.dao.DataAccessException if the database refuses the values or cannot be
     *                                                     written
     */
    // Cleared, so that a read afterwards gives the row as it is now and not as it was read before.
    @Modifying(clearAutomatically = true)
    @Query("""
            update Expense e
            set e.expenseDate = :expenseDate, e.description = :description, e.notes = :notes,
                e.paymentMode = :paymentMode, e.billAmount = :billAmount, e.paidAmount = :paidAmount,
                e.expectedBackAmount = :expectedBackAmount, e.repaymentStatus = :repaymentStatus,
                e.version = e.version + 1, e.updatedAt = instant
            where e.id = :id and e.userId = :userId and e.version = :version
            """)
    int updateIfVersion(UUID id, UUID userId, int version, LocalDate expenseDate, String description, String notes,
            PaymentMode paymentMode, BigDecimal billAmount, BigDecimal paidAmount, BigDecimal expectedBackAmount,
            RepaymentStatus repaymentStatus);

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
