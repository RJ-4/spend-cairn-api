package io.github.rj_4.spendcairn.expense.repository;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.TestData;
import io.github.rj_4.spendcairn.common.UserTransaction;
import io.github.rj_4.spendcairn.expense.enums.Category;
import io.github.rj_4.spendcairn.expense.enums.CategorySource;
import io.github.rj_4.spendcairn.expense.enums.PaymentMode;
import io.github.rj_4.spendcairn.expense.model.ExpenseCursor;
import io.github.rj_4.spendcairn.expense.model.NewExpense;
import io.github.rj_4.spendcairn.reporting.model.DateRange;
import io.github.rj_4.spendcairn.reporting.model.DescriptionSearch;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Limit;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The user filter of the queries on its own. Row-level security would hide a missing filter, so each
 * query runs in the transaction of the expense's owner, where row security allows the row, and names
 * another user (SEC-1).
 */
@SpringBootTest
class ExpenseRepositoryTest {

    @Autowired
    private ExpenseRepository expenseRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserTransaction userTransaction;

    private TestData testData;

    /**
     * Removes the users of the test with their expenses.
     *
     * @throws org.springframework.dao.DataAccessException if a row cannot be removed
     */
    @AfterEach
    void deleteUsers() {
        testData.deleteUsers();
    }

    /**
     * A query that names another user finds, changes and removes nothing.
     *
     * @throws org.springframework.dao.DataAccessException if the database cannot be read or written
     */
    @Test
    void sec1EveryQueryNamesTheUser() {
        testData = new TestData(jdbcTemplate, userTransaction);
        UUID owner = testData.createUser();
        UUID other = testData.createUser();
        UUID id = testData.createExpense(owner);
        String row = row(owner, id);

        userTransaction.execute(owner, () -> {
            assertThat(expenseRepository.findByIdAndUserId(id, other)).as("find").isEmpty();
            DateRange year = new DateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31));
            assertThat(expenseRepository.findPage(other, year, List.of("OTHER"), DescriptionSearch.NONE,
                    ExpenseCursor.before(year), Limit.of(10))).as("list").isEmpty();
            // The owner's is found, so the other user's result is not empty for another reason.
            assertThat(expenseRepository.findPage(owner, year, List.of("OTHER"), DescriptionSearch.NONE,
                    ExpenseCursor.before(year), Limit.of(10))).as("own list").hasSize(1);
            NewExpense changed = new NewExpense(id, LocalDate.of(2026, 1, 1), "Changed", null, PaymentMode.CASH,
                    BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ZERO, null, null);
            assertThat(expenseRepository.updateIfVersion(other, 0, changed)).as("edit").isZero();
            assertThat(expenseRepository.updateCategory(id, other, Category.DINING, CategorySource.USER))
                    .as("category").isZero();
            assertThat(expenseRepository.deleteByIdAndUserId(id, other)).as("delete").isZero();
            return null;
        });

        assertThat(row(owner, id)).isEqualTo(row);
    }

    /**
     * Reads a stored expense as text, as its owner.
     *
     * @param owner the user who owns it
     * @param id    the ID of the expense
     * @return the whole row
     * @throws org.springframework.dao.DataAccessException if there is no such expense
     */
    private String row(UUID owner, UUID id) {
        return userTransaction.execute(owner, () -> jdbcTemplate.queryForObject(
                "SELECT expense::text FROM expense WHERE id = ?", String.class, id));
    }
}
