package io.github.rj_4.spendcairn.expense.repository;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.TestData;
import io.github.rj_4.spendcairn.common.UserTransaction;
import io.github.rj_4.spendcairn.expense.entity.Expense;
import io.github.rj_4.spendcairn.expense.enums.Category;
import io.github.rj_4.spendcairn.expense.enums.CategorySource;
import io.github.rj_4.spendcairn.expense.enums.ExpenseSort;
import io.github.rj_4.spendcairn.expense.enums.PaymentMode;
import io.github.rj_4.spendcairn.expense.model.ExpenseCursor;
import io.github.rj_4.spendcairn.expense.model.NewExpense;
import io.github.rj_4.spendcairn.reporting.model.DateRange;
import io.github.rj_4.spendcairn.reporting.model.DescriptionSearch;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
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
        UUID collection = testData.createCollection(owner, "Test collection");
        testData.putInCollection(owner, collection, id);

        userTransaction.execute(owner, () -> {
            assertThat(expenseRepository.findByIdAndUserId(id, other)).as("find").isEmpty();
            DateRange year = new DateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31));
            // The owner's is found, so the other user's result is not empty for another reason.
            for (ExpenseSort sort : ExpenseSort.values()) {
                assertThat(page(sort, other, year)).as("list %s", sort).isEmpty();
                assertThat(page(sort, owner, year)).as("own list %s", sort).hasSize(1);
            }
            assertThat(expenseRepository.findPage(other, year, List.of("OTHER"), DescriptionSearch.NONE,
                    collection.toString(), ExpenseCursor.before(ExpenseSort.NEWEST, year), Limit.of(10)))
                    .as("list of a collection").isEmpty();
            assertThat(expenseRepository.findPage(owner, year, List.of("OTHER"), DescriptionSearch.NONE,
                    collection.toString(), ExpenseCursor.before(ExpenseSort.NEWEST, year), Limit.of(10)))
                    .as("own list of a collection").hasSize(1);
            NewExpense changed = new NewExpense(id, LocalDate.of(2026, 1, 1), "Changed", null, PaymentMode.CASH,
                    BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ZERO, null, null, null);
            assertThat(expenseRepository.updateIfVersion(other, 0, changed)).as("edit").isZero();
            assertThat(expenseRepository.updateCategory(id, other, Category.DINING, CategorySource.USER))
                    .as("category").isZero();
            assertThat(expenseRepository.deleteByIdAndUserId(id, other)).as("delete").isZero();
            return null;
        });

        assertThat(row(owner, id)).isEqualTo(row);
    }

    /**
     * Identical adds at the same moment store one expense and none of them fails (EXP-10). The table has two
     * unique indexes that such a request meets, on the ID and on the ID with the user, so an insert that
     * named only the ID in {@code ON CONFLICT} failed on the other one.
     *
     * @throws Exception if an insert fails
     */
    @Test
    void exp10IdenticalAddsAtTheSameMomentNeverFail() throws Exception {
        testData = new TestData(jdbcTemplate, userTransaction);
        UUID owner = testData.createUser();
        int atOnce = 4;
        try (ExecutorService executorService = Executors.newFixedThreadPool(atOnce)) {
            for (int round = 0; round < 100; round++) {
                NewExpense expense = new NewExpense(UUID.randomUUID(), LocalDate.of(2026, 1, 1), "Test expense", null,
                        PaymentMode.UPI, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ZERO, null, null, null);
                CyclicBarrier together = new CyclicBarrier(atOnce);
                List<Future<Integer>> sent = new ArrayList<>();
                for (int request = 0; request < atOnce; request++) {
                    sent.add(executorService.submit(() -> userTransaction.execute(owner, () -> {
                        await(together);
                        return expenseRepository.insertIfAbsent(owner, expense, Category.OTHER,
                                CategorySource.DEFAULT);
                    })));
                }
                int added = 0;
                for (Future<Integer> answer : sent) {
                    added += answer.get(10, TimeUnit.SECONDS);
                }
                assertThat(added).isEqualTo(1);
            }
        }
    }

    /**
     * Waits until all threads of a round have begun their transaction.
     *
     * @param together the barrier of the round
     * @throws IllegalStateException if the wait is interrupted or another thread fails
     */
    private static void await(CyclicBarrier together) {
        try {
            together.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException | BrokenBarrierException | TimeoutException failure) {
            throw new IllegalStateException(failure);
        }
    }

    /**
     * Reads the first page of an order with its query.
     *
     * @param sort   the order
     * @param userId the user that the query names
     * @param range  the period
     * @return the expenses of the category {@code OTHER}
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    private List<Expense> page(ExpenseSort sort, UUID userId, DateRange range) {
        List<String> categories = List.of("OTHER");
        ExpenseCursor before = ExpenseCursor.before(sort, range);
        Limit limit = Limit.of(10);
        return switch (sort) {
            case NEWEST -> expenseRepository.findPage(userId, range, categories, DescriptionSearch.NONE, "",
                    before, limit);
            case OLDEST -> expenseRepository.findPageOldestFirst(userId, range, categories, DescriptionSearch.NONE,
                    "", before, limit);
            case AMOUNT_HIGH -> expenseRepository.findPageHighestFirst(userId, range, categories,
                    DescriptionSearch.NONE, "", before, limit);
            case AMOUNT_LOW -> expenseRepository.findPageLowestFirst(userId, range, categories,
                    DescriptionSearch.NONE, "", before, limit);
        };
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
