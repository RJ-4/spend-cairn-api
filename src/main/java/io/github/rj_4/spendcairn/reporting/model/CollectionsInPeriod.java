package io.github.rj_4.spendcairn.reporting.model;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the collections of a user come to, for a period.
 *
 * @param amounts      for each collection with an expense, by its ID. A collection without expenses has no entry.
 * @param expenseYears the years with an expense in any collection, newest first, whatever the period
 */
public record CollectionsInPeriod(Map<UUID, CollectionAmounts> amounts, List<Integer> expenseYears) {
}
