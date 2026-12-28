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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * A row of {@code expense}, as it is read. Only the columns that the code uses are mapped. Rows are
 * written only by the queries of {@code ExpenseRepository}, never by changing this object. The database
 * works out the version of a new row and the two calculated amounts (MON-5, MON-6), so read the row
 * again to get them.
 */
@Entity
@Table(name = "expense")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Expense extends AssignedIdEntity<UUID> {

    /** The ID that the app made. */
    @Id
    private UUID id;

    /** The ID of the account that owns the expense. */
    private UUID userId;

    /** The expense date. */
    private LocalDate expenseDate;

    /** What the money was for. */
    private String description;

    /** Further text, or null. */
    private String notes;

    /** How it was paid. */
    @Enumerated(EnumType.STRING)
    private PaymentMode paymentMode;

    /** The amount of the bill. */
    private BigDecimal billAmount;

    /** The amount paid. */
    private BigDecimal paidAmount;

    /** The amount expected back. */
    private BigDecimal expectedBackAmount;

    /** Where the expected amount stands, or null if nothing is expected back. */
    @Enumerated(EnumType.STRING)
    private RepaymentStatus repaymentStatus;

    /** The category. */
    @Enumerated(EnumType.STRING)
    private Category category;

    /** Who chose the category. */
    @Enumerated(EnumType.STRING)
    private CategorySource categorySource;

    /** The number of the version, which edits raise: 0 for a new expense. */
    // The database gives a new row 0. Only the edit's query raises it.
    @Column(insertable = false, updatable = false)
    private int version;

    // The database sets it for a new row. No getter: only the edit's query writes it.
    @Column(insertable = false, updatable = false)
    @Getter(AccessLevel.NONE)
    private Instant updatedAt;

    /** When the expense was added, to the microsecond. */
    // The database sets it for a new row. The list is ordered by it (LIST-4).
    @Column(insertable = false, updatable = false)
    private Instant createdAt;

    /** The user's own expense (MON-5). */
    // A generated column: the formula exists only in the database.
    @Column(insertable = false, updatable = false)
    private BigDecimal myExpenseAmount;

    /** The amount still to come back (MON-6). */
    // A generated column: the formula exists only in the database.
    @Column(insertable = false, updatable = false)
    private BigDecimal pendingBackAmount;
}
