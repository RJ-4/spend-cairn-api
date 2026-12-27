package io.github.rj_4.spendcairn.reporting.service;

import io.github.rj_4.spendcairn.common.UserTransaction;
import io.github.rj_4.spendcairn.reporting.model.DateRange;
import io.github.rj_4.spendcairn.reporting.model.Totals;
import io.github.rj_4.spendcairn.reporting.repository.ReportingRepository;
import java.util.Collection;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * The only code that adds up expenses (design section 6), so that every screen shows the same totals
 * (MON-10).
 */
@Service
public class ReportingService {

    private final ReportingRepository reportingRepository;
    private final UserTransaction userTransaction;

    /**
     * Creates the service.
     *
     * @param reportingRepository adds up the expenses in the database
     * @param userTransaction     runs the database work for one user
     *
     * Throws no exceptions.
     */
    ReportingService(ReportingRepository reportingRepository, UserTransaction userTransaction) {
        this.reportingRepository = reportingRepository;
        this.userTransaction = userTransaction;
    }

    /**
     * Adds up all expenses of a user in a period (LIST-3). It runs in a transaction of its own, so do not
     * call it inside another one.
     *
     * @param userId     the user of the session
     * @param range      the days whose expenses count, by their expense date (MON-7)
     * @param categories the codes of the categories whose expenses count, or none for all of them
     * @return the totals, each 0 if nothing matches
     * @throws IllegalStateException                                if a transaction is already active
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public Totals totals(UUID userId, DateRange range, Collection<String> categories) {
        return userTransaction.execute(userId, () -> reportingRepository.totals(userId, range, categories));
    }
}
