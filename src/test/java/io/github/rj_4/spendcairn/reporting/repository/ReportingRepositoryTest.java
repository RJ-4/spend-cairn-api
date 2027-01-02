package io.github.rj_4.spendcairn.reporting.repository;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.TestData;
import io.github.rj_4.spendcairn.common.UserTransaction;
import io.github.rj_4.spendcairn.reporting.model.CategoryTotals;
import io.github.rj_4.spendcairn.reporting.model.DateRange;
import io.github.rj_4.spendcairn.reporting.model.DayAmounts;
import io.github.rj_4.spendcairn.reporting.model.DayTotal;
import io.github.rj_4.spendcairn.reporting.model.DescriptionSearch;
import io.github.rj_4.spendcairn.reporting.model.Totals;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The user filter of the totals, the category totals and the day totals on its own. Row-level security
 * would hide a missing filter, so each query runs in the transaction of the expenses' owner, where row security allows the rows, and names
 * another user (SEC-1).
 */
@SpringBootTest
class ReportingRepositoryTest {

    @Autowired
    private ReportingRepository reportingRepository;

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
     * The totals that name another user are 0, with and without categories, and those that name the owner
     * are not, which shows that the period and the category match.
     *
     * @throws org.springframework.dao.DataAccessException if the database cannot be read or written
     */
    @Test
    void sec1TheTotalsNameTheUser() {
        testData = new TestData(jdbcTemplate, userTransaction);
        UUID owner = testData.createUser();
        UUID other = testData.createUser();
        testData.createExpense(owner, "500", "500", "200", "PENDING");
        DateRange year = new DateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31));

        userTransaction.execute(owner, () -> {
            for (List<String> categories : List.of(List.<String>of(), List.of("OTHER"))) {
                assertThat(amounts(reportingRepository.totals(other, year, categories, DescriptionSearch.NONE, null))).containsExactly("0", "0", "0");
                assertThat(amounts(reportingRepository.totals(owner, year, categories, DescriptionSearch.NONE, null)))
                        .containsExactly("300", "500", "200");
            }
            return null;
        });
    }

    /**
     * The count, the sum and the totals of a collection that name another user are 0, and those that name
     * the owner hold only the expense that is in it (COL-11).
     *
     * @throws org.springframework.dao.DataAccessException if the database cannot be read or written
     */
    @Test
    void col11Sec1TheTotalsOfACollectionNameTheUser() {
        testData = new TestData(jdbcTemplate, userTransaction);
        UUID owner = testData.createUser();
        UUID other = testData.createUser();
        UUID collection = testData.createCollection(owner, "Test collection");
        testData.putInCollection(owner, collection, testData.createExpense(owner, "500", "500", "200", "PENDING"));
        testData.createExpense(owner);
        DateRange year = new DateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31));

        userTransaction.execute(owner, () -> {
            assertThat(reportingRepository.collectionAmounts(other, year)).isEmpty();
            assertThat(reportingRepository.collectionAmounts(owner, year)).containsOnlyKeys(collection);
            assertThat(reportingRepository.collectionYears(other)).isEmpty();
            assertThat(reportingRepository.collectionYears(owner)).containsExactly(2026);
            assertThat(reportingRepository.collectionCategories(other, collection)).isEmpty();
            assertThat(reportingRepository.collectionCategories(owner, collection)).hasSize(1);
            assertThat(reportingRepository.collectionCount(other, collection).expenseCount()).isZero();
            assertThat(reportingRepository.collectionCount(owner, collection).expenseCount()).isEqualTo(1);
            assertThat(reportingRepository.collectionCount(owner, collection).myExpenseAmount())
                    .isEqualByComparingTo("300");
            assertThat(amounts(reportingRepository.totals(other, year, List.of(), DescriptionSearch.NONE, collection)))
                    .containsExactly("0", "0", "0");
            assertThat(amounts(reportingRepository.totals(owner, year, List.of(), DescriptionSearch.NONE, collection)))
                    .containsExactly("300", "500", "200");
            return null;
        });
    }

    /**
     * The count of expenses that names another user is 0, and the one that names the owner is not (PROF-1).
     *
     * @throws org.springframework.dao.DataAccessException if the database cannot be read or written
     */
    @Test
    void sec1Prof1TheExpenseCountNamesTheUser() {
        testData = new TestData(jdbcTemplate, userTransaction);
        UUID owner = testData.createUser();
        UUID other = testData.createUser();
        testData.createExpense(owner);

        userTransaction.execute(owner, () -> {
            assertThat(reportingRepository.expenseCount(other)).isZero();
            assertThat(reportingRepository.expenseCount(owner)).isEqualTo(1);
            return null;
        });
    }

    /**
     * The day totals that name another user are none, with and without categories, and those that name the
     * owner are not. A day outside the period or not asked for has none, and so does a call without days.
     *
     * @throws org.springframework.dao.DataAccessException if the database cannot be read or written
     */
    @Test
    void list5Sec1TheDayTotalsNameTheUser() {
        testData = new TestData(jdbcTemplate, userTransaction);
        UUID owner = testData.createUser();
        UUID other = testData.createUser();
        testData.createExpense(owner, "500", "500", "200", "PENDING");
        testData.createExpense(owner, "0.50", "0.50", "0", null);
        LocalDate day = LocalDate.of(2026, 1, 15);
        DateRange year = new DateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31));
        DateRange later = new DateRange(day.plusDays(1), LocalDate.of(2026, 12, 31));
        List<LocalDate> asked = List.of(day, day.plusDays(1));

        userTransaction.execute(owner, () -> {
            for (List<String> categories : List.of(List.<String>of(), List.of("OTHER"))) {
                assertThat(reportingRepository.dayTotals(other, year, categories, DescriptionSearch.NONE, null, asked)).isEmpty();
                List<DayTotal> days = reportingRepository.dayTotals(owner, year, categories, DescriptionSearch.NONE, null, asked);
                assertThat(days).extracting(DayTotal::date).containsExactly(day);
                assertThat(days.getFirst().myExpenseAmount()).isEqualByComparingTo("300.50");
            }
            assertThat(reportingRepository.dayTotals(owner, year, List.of("DINING"), DescriptionSearch.NONE, null, asked)).isEmpty();
            assertThat(reportingRepository.dayTotals(owner, later, List.of(), DescriptionSearch.NONE, null, asked)).isEmpty();
            assertThat(reportingRepository.dayTotals(owner, year, List.of(), DescriptionSearch.NONE, null, List.of(day.plusDays(1)))).isEmpty();
            assertThat(reportingRepository.dayTotals(owner, year, List.of(), DescriptionSearch.NONE, null, List.of())).isEmpty();
            return null;
        });
    }

    /**
     * The category totals that name another user are none, and those that name the owner are one for each
     * category with an expense in the period. The home summary and the breakdown read them (HOME-4, ANA-1).
     *
     * @throws org.springframework.dao.DataAccessException if the database cannot be read or written
     */
    @Test
    void home4Sec1TheCategoryTotalsNameTheUser() {
        testData = new TestData(jdbcTemplate, userTransaction);
        UUID owner = testData.createUser();
        UUID other = testData.createUser();
        testData.createExpense(owner, "500", "500", "200", "PENDING");
        testData.createExpense(owner, "0.50", "0.50", "0", null);
        LocalDate day = LocalDate.of(2026, 1, 15);
        DateRange year = new DateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31));
        DateRange later = new DateRange(day.plusDays(1), LocalDate.of(2026, 12, 31));

        userTransaction.execute(owner, () -> {
            assertThat(reportingRepository.categoryTotals(other, year)).isEmpty();
            List<CategoryTotals> categories = reportingRepository.categoryTotals(owner, year);
            assertThat(categories).extracting(CategoryTotals::category).containsExactly("OTHER");
            assertThat(amounts(categories.getFirst().totals())).containsExactly("300.5", "500.5", "200");
            assertThat(reportingRepository.categoryTotals(owner, later)).isEmpty();
            return null;
        });
    }

    /**
     * The earlier years that name another user are none. Those of the owner have the same month of an
     * earlier year, each once and newest first, but not the month itself, a later one or another month
     * (ANA-3).
     *
     * @throws org.springframework.dao.DataAccessException if the database cannot be read or written
     */
    @Test
    void ana3Sec1TheEarlierYearsNameTheUser() {
        testData = new TestData(jdbcTemplate, userTransaction);
        UUID owner = testData.createUser();
        UUID other = testData.createUser();
        // Made on 15 January 2026.
        testData.createExpense(owner);
        testData.createExpense(owner);

        userTransaction.execute(owner, () -> {
            assertThat(reportingRepository.earlierYearsWithMonth(other, LocalDate.of(2028, 1, 1))).isEmpty();
            assertThat(reportingRepository.earlierYearsWithMonth(owner, LocalDate.of(2028, 1, 1)))
                    .containsExactly(2026);
            assertThat(reportingRepository.earlierYearsWithMonth(owner, LocalDate.of(2026, 1, 1))).isEmpty();
            assertThat(reportingRepository.earlierYearsWithMonth(owner, LocalDate.of(2028, 2, 1))).isEmpty();
            return null;
        });
    }

    /**
     * The daily amounts that name another user are none, and those that name the owner are one for each
     * day with an expense in the period, in both views (ANA-2).
     *
     * @throws org.springframework.dao.DataAccessException if the database cannot be read or written
     */
    @Test
    void ana2Sec1TheDailyAmountsNameTheUser() {
        testData = new TestData(jdbcTemplate, userTransaction);
        UUID owner = testData.createUser();
        UUID other = testData.createUser();
        testData.createExpense(owner, "500", "500", "200", "PENDING");
        testData.createExpense(owner, "0.50", "0.50", "0", null);
        LocalDate day = LocalDate.of(2026, 1, 15);
        DateRange year = new DateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31));
        DateRange later = new DateRange(day.plusDays(1), LocalDate.of(2026, 12, 31));

        userTransaction.execute(owner, () -> {
            assertThat(reportingRepository.dailyAmounts(other, year)).isEmpty();
            List<DayAmounts> days = reportingRepository.dailyAmounts(owner, year);
            assertThat(days).extracting(DayAmounts::date).containsExactly(day);
            assertThat(days.getFirst().myExpenseAmount()).isEqualByComparingTo("300.50");
            assertThat(days.getFirst().totalPaidAmount()).isEqualByComparingTo("500.50");
            assertThat(reportingRepository.dailyAmounts(owner, later)).isEmpty();
            return null;
        });
    }

    /**
     * Writes totals without trailing zeros, so that they can be compared by value.
     *
     * @param totals the totals
     * @return my expense, total paid and pending back
     *
     * Throws no exceptions.
     */
    private static List<String> amounts(Totals totals) {
        return List.of(totals.myExpenseAmount().stripTrailingZeros().toPlainString(),
                totals.totalPaidAmount().stripTrailingZeros().toPlainString(),
                totals.pendingBackAmount().stripTrailingZeros().toPlainString());
    }
}
