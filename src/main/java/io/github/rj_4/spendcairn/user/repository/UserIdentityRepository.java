package io.github.rj_4.spendcairn.user.repository;

import io.github.rj_4.spendcairn.user.entity.UserIdentity;
import io.github.rj_4.spendcairn.user.entity.UserIdentityKey;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The logins of the accounts, the table {@code user_identity}. */
public interface UserIdentityRepository extends JpaRepository<UserIdentity, UserIdentityKey> {

    /**
     * Makes others who log in with the same login wait until the running transaction ends. There is
     * no row to lock before the first login, so this locks a number made from the login. Without a
     * transaction the lock would end at once, so the call is refused.
     *
     * @param provider the kind of login, such as GOOGLE
     * @param subject  the provider's permanent ID of the user
     * @return 1
     * @throws org.springframework.transaction.IllegalTransactionStateException if no transaction is
     *                                                                          running
     * @throws org.springframework.dao.DataAccessException                      if the database cannot
     *                                                                          be reached
     */
    // The function returns void, which Hibernate cannot read, so the query selects 1 from it.
    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(hashtextextended(:provider || ':' || :subject, 0))",
            nativeQuery = true)
    int lockLogin(String provider, String subject);
}
