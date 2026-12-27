package io.github.rj_4.spendcairn.expense.repository;

import io.github.rj_4.spendcairn.expense.model.Expense;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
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
}
