package io.github.rj_4.spendcairn.expense.entity;

import io.github.rj_4.spendcairn.common.AssignedIdEntity;
import io.github.rj_4.spendcairn.expense.enums.Category;
import io.github.rj_4.spendcairn.expense.enums.CategorySource;
import io.github.rj_4.spendcairn.expense.enums.PaymentMode;
import io.github.rj_4.spendcairn.expense.enums.RepaymentStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A row of {@code expense}, as it is read. Only the columns that the code uses are mapped. Rows are
 * written only by the queries of {@code ExpenseRepository}, never by changing this object. The database
 * works out the version of a new row and the two calculated amounts (MON-5, MON-6), so read the row
 * again to get them.
 */
@Entity
@Table(name = "expense")
public class Expense extends AssignedIdEntity<UUID> {

    @Id
    private UUID id;

    private UUID userId;

    private LocalDate expenseDate;

    private String description;

    private String notes;

    @Enumerated(EnumType.STRING)
    private PaymentMode paymentMode;

    private BigDecimal billAmount;

    private BigDecimal paidAmount;

    private BigDecimal expectedBackAmount;

    @Enumerated(EnumType.STRING)
    private RepaymentStatus repaymentStatus;

    @Enumerated(EnumType.STRING)
    private Category category;

    @Enumerated(EnumType.STRING)
    private CategorySource categorySource;

    // The database gives a new row 0. Only the edit's query raises it.
    @Column(insertable = false, updatable = false)
    private int version;

    // The database sets it for a new row. No getter: only the edit's query writes it.
    @Column(insertable = false, updatable = false)
    private Instant updatedAt;

    // The database sets it for a new row. The list is ordered by it (LIST-4).
    @Column(insertable = false, updatable = false)
    private Instant createdAt;

    // A generated column: the formula exists only in the database.
    @Column(insertable = false, updatable = false)
    private BigDecimal myExpenseAmount;

    // A generated column: the formula exists only in the database.
    @Column(insertable = false, updatable = false)
    private BigDecimal pendingBackAmount;

    /**
     * For JPA, which fills the fields of a row that it reads.
     *
     * Throws no exceptions.
     */
    protected Expense() {
    }

    /**
     * Gives the ID of the expense.
     *
     * @return the ID that the app made
     *
     * Throws no exceptions.
     */
    @Override
    public UUID getId() {
        return id;
    }

    /**
     * Gives the user who owns the expense.
     *
     * @return the ID of the account
     *
     * Throws no exceptions.
     */
    public UUID getUserId() {
        return userId;
    }

    /**
     * Gives the expense date.
     *
     * @return the date
     *
     * Throws no exceptions.
     */
    public LocalDate getExpenseDate() {
        return expenseDate;
    }

    /**
     * Gives what the money was for.
     *
     * @return the text
     *
     * Throws no exceptions.
     */
    public String getDescription() {
        return description;
    }

    /**
     * Gives the further text.
     *
     * @return the text, or null
     *
     * Throws no exceptions.
     */
    public String getNotes() {
        return notes;
    }

    /**
     * Gives how it was paid.
     *
     * @return the payment mode
     *
     * Throws no exceptions.
     */
    public PaymentMode getPaymentMode() {
        return paymentMode;
    }

    /**
     * Gives the amount of the bill.
     *
     * @return the amount
     *
     * Throws no exceptions.
     */
    public BigDecimal getBillAmount() {
        return billAmount;
    }

    /**
     * Gives the amount paid.
     *
     * @return the amount
     *
     * Throws no exceptions.
     */
    public BigDecimal getPaidAmount() {
        return paidAmount;
    }

    /**
     * Gives the amount expected back.
     *
     * @return the amount
     *
     * Throws no exceptions.
     */
    public BigDecimal getExpectedBackAmount() {
        return expectedBackAmount;
    }

    /**
     * Gives where the expected amount stands.
     *
     * @return the status, or null if nothing is expected back
     *
     * Throws no exceptions.
     */
    public RepaymentStatus getRepaymentStatus() {
        return repaymentStatus;
    }

    /**
     * Gives the category.
     *
     * @return the category
     *
     * Throws no exceptions.
     */
    public Category getCategory() {
        return category;
    }

    /**
     * Gives who chose the category.
     *
     * @return the source
     *
     * Throws no exceptions.
     */
    public CategorySource getCategorySource() {
        return categorySource;
    }

    /**
     * Gives the number of the version, which edits raise.
     *
     * @return the number, 0 for a new expense
     *
     * Throws no exceptions.
     */
    public int getVersion() {
        return version;
    }

    /**
     * Gives when the expense was added.
     *
     * @return the time, to the microsecond
     *
     * Throws no exceptions.
     */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /**
     * Gives the user's own expense (MON-5).
     *
     * @return the amount
     *
     * Throws no exceptions.
     */
    public BigDecimal getMyExpenseAmount() {
        return myExpenseAmount;
    }

    /**
     * Gives the amount still to come back (MON-6).
     *
     * @return the amount
     *
     * Throws no exceptions.
     */
    public BigDecimal getPendingBackAmount() {
        return pendingBackAmount;
    }
}
