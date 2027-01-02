package io.github.rj_4.spendcairn;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.rj_4.spendcairn.common.UserTransaction;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The database keeps each user's collections apart (SEC-1, COL-2), also without the checks of the
 * application: row-level security on the two tables, and foreign keys that include the user, which
 * PostgreSQL checks without row security.
 */
@SpringBootTest
class CollectionRowSecurityTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserTransaction userTransaction;

    private TestData testData;
    private UUID owner;
    private UUID other;
    private UUID ownersCollection;
    private UUID ownersExpense;

    /**
     * Creates two users, the first with an expense in a collection.
     *
     * @throws DataAccessException if the rows cannot be added
     */
    @BeforeEach
    void createTwoUsers() {
        testData = new TestData(jdbcTemplate, userTransaction);
        owner = testData.createUser();
        other = testData.createUser();
        ownersCollection = testData.createCollection(owner, "Test collection");
        ownersExpense = testData.createExpense(owner);
        testData.putInCollection(owner, ownersCollection, ownersExpense);
    }

    /**
     * Removes the rows of this test.
     *
     * @throws DataAccessException if a row cannot be removed
     */
    @AfterEach
    void deleteUsers() {
        testData.deleteUsers();
    }

    /**
     * Another user, and no user, sees and changes none of the rows.
     *
     * @throws DataAccessException if the database cannot be read or written
     */
    @Test
    void sec1AnotherUserSeesAndChangesNothing() {
        assertThat(jdbcTemplate.queryForList("SELECT id FROM collection", UUID.class)).isEmpty();
        assertThat(jdbcTemplate.queryForList("SELECT expense_id FROM collection_expense", UUID.class)).isEmpty();

        userTransaction.execute(other, () -> {
            assertThat(jdbcTemplate.queryForList("SELECT id FROM collection", UUID.class)).isEmpty();
            assertThat(jdbcTemplate.queryForList("SELECT expense_id FROM collection_expense", UUID.class)).isEmpty();
            assertThat(jdbcTemplate.update("UPDATE collection SET name = 'Changed' WHERE id = ?", ownersCollection))
                    .isZero();
            assertThat(jdbcTemplate.update("DELETE FROM collection_expense")).isZero();
            assertThat(jdbcTemplate.update("DELETE FROM collection WHERE id = ?", ownersCollection)).isZero();
            return null;
        });

        assertThat(memberships()).containsExactly(ownersExpense);
    }

    /**
     * A user can add no row for another user.
     *
     * Throws no exceptions.
     */
    @Test
    void sec1ARowForAnotherUserIsRefused() {
        assertThatThrownBy(() -> userTransaction.execute(other, () -> jdbcTemplate.update(
                "INSERT INTO collection (id, user_id, name) VALUES (?, ?, 'Planted')", UUID.randomUUID(), owner)))
                .hasStackTraceContaining("row-level security policy");
        assertThatThrownBy(() -> testData.putInCollection(other, ownersCollection, testData.createExpense(owner)))
                .isInstanceOf(DataAccessException.class);
    }

    /**
     * A user cannot put their expense into another's collection, nor another's expense into their own, even
     * with their own ID in the row, which row security accepts: the foreign keys name the user too (COL-2).
     *
     * @throws DataAccessException if the database cannot be read or written
     */
    @Test
    void sec1Col2AMembershipOfAnothersDataIsRefused() {
        UUID othersCollection = testData.createCollection(other, "Test collection");
        UUID othersExpense = testData.createExpense(other);

        assertThatThrownBy(() -> testData.putInCollection(other, ownersCollection, othersExpense))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().hasMessageContaining("collection_expense_collection_id_user_id_fkey");
        assertThatThrownBy(() -> testData.putInCollection(other, othersCollection, ownersExpense))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().hasMessageContaining("collection_expense_expense_id_user_id_fkey");
        assertThat(memberships()).containsExactly(ownersExpense);
    }

    /**
     * Deleting a collection keeps its expenses, and deleting an expense removes it from its collections
     * (COL-3).
     *
     * @throws DataAccessException if the database cannot be read or written
     */
    @Test
    void col3DeletingOneSideKeepsTheOther() {
        UUID second = testData.createCollection(owner, "Second");
        testData.putInCollection(owner, second, ownersExpense);

        userTransaction.execute(owner,
                () -> jdbcTemplate.update("DELETE FROM collection WHERE id = ?", ownersCollection));
        assertThat(memberships()).containsExactly(ownersExpense);
        assertThat(count("SELECT count(*) FROM expense")).isEqualTo(1);

        userTransaction.execute(owner,
                () -> jdbcTemplate.update("DELETE FROM expense WHERE id = ?", ownersExpense));
        assertThat(memberships()).isEmpty();
        assertThat(count("SELECT count(*) FROM collection")).isEqualTo(1);
    }

    /**
     * Reads the expenses of the owner's memberships.
     *
     * @return their IDs
     * @throws DataAccessException if the database cannot be read
     */
    private List<UUID> memberships() {
        return userTransaction.execute(owner,
                () -> jdbcTemplate.queryForList("SELECT expense_id FROM collection_expense", UUID.class));
    }

    /**
     * Counts rows that the owner can see.
     *
     * @param query a count
     * @return the number
     * @throws DataAccessException if the database cannot be read
     */
    private int count(String query) {
        return userTransaction.execute(owner, () -> jdbcTemplate.queryForObject(query, Integer.class));
    }
}
