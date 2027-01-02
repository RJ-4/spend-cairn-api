package io.github.rj_4.spendcairn.collection.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.rj_4.spendcairn.TestData;
import io.github.rj_4.spendcairn.common.UserTransaction;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The user filter of the queries on its own. Row-level security would hide a missing filter, so each
 * query runs in the transaction of the collection's owner, where row security allows the row, and names
 * another user (SEC-1).
 */
@SpringBootTest
class CollectionRepositoryTest {

    @Autowired
    private CollectionRepository collectionRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserTransaction userTransaction;

    private TestData testData;

    /**
     * Removes the users of the test with their collections.
     *
     * @throws org.springframework.dao.DataAccessException if a row cannot be removed
     */
    @AfterEach
    void deleteUsers() {
        testData.deleteUsers();
    }

    /**
     * A query of the memberships that names another user finds, adds and removes nothing.
     *
     * @throws org.springframework.dao.DataAccessException if the database cannot be read or written
     */
    @Test
    void sec1EveryMembershipQueryNamesTheUser() {
        testData = new TestData(jdbcTemplate, userTransaction);
        UUID owner = testData.createUser();
        UUID other = testData.createUser();
        UUID id = testData.createCollection(owner, "Test collection");
        UUID expense = testData.createExpense(owner);
        testData.putInCollection(owner, id, expense);

        userTransaction.execute(owner, () -> {
            assertThat(collectionRepository.findByName(other, "%")).as("by name").isEmpty();
            assertThat(collectionRepository.findByName(owner, "%")).as("own by name").hasSize(1);
            assertThat(collectionRepository.lockCollections(other, List.of(id))).as("lock collection").isEmpty();
            assertThat(collectionRepository.lockExpense(other, expense)).as("lock expense").isEmpty();
            assertThat(collectionRepository.findMemberships(other, List.of(expense))).as("names").isEmpty();
            assertThat(collectionRepository.findMemberships(owner, List.of(expense))).as("own names").hasSize(1);
            assertThat(collectionRepository.deleteMembership(other, id, expense)).as("take out").isZero();
            assertThat(collectionRepository.deleteMembershipsOfExpense(other, expense)).as("take out all").isZero();
            return null;
        });
        assertThatThrownBy(() -> userTransaction.execute(owner,
                () -> collectionRepository.insertMembership(other, id, expense)))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    /**
     * A query that names another user finds, counts, changes and removes nothing.
     *
     * @throws org.springframework.dao.DataAccessException if the database cannot be read or written
     */
    @Test
    void sec1EveryQueryNamesTheUser() {
        testData = new TestData(jdbcTemplate, userTransaction);
        UUID owner = testData.createUser();
        UUID other = testData.createUser();
        UUID id = testData.createCollection(owner, "Test collection");

        userTransaction.execute(owner, () -> {
            assertThat(collectionRepository.findByIdAndUserId(id, other)).as("find").isEmpty();
            assertThat(collectionRepository.countByUserId(other)).as("count").isZero();
            assertThat(collectionRepository.nameUsedByAnother(other, "Test collection", UUID.randomUUID()))
                    .as("name").isFalse();
            assertThat(collectionRepository.nameUsedByAnother(owner, "test COLLECTION", UUID.randomUUID()))
                    .as("own name").isTrue();
            assertThat(collectionRepository.rename(id, other, "Changed")).as("rename").isZero();
            assertThat(collectionRepository.deleteByIdAndUserId(id, other)).as("delete").isZero();
            assertThat(collectionRepository.findByIdAndUserId(id, owner))
                    .hasValueSatisfying(stored -> assertThat(stored.getName()).isEqualTo("Test collection"));
            return null;
        });
    }
}
