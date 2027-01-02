package io.github.rj_4.spendcairn.collection.service;

import io.github.rj_4.spendcairn.collection.dto.request.CollectionListRequest;
import io.github.rj_4.spendcairn.collection.entity.ExpenseCollection;
import io.github.rj_4.spendcairn.collection.enums.CollectionSort;
import io.github.rj_4.spendcairn.collection.model.CollectionList;
import io.github.rj_4.spendcairn.collection.model.CollectionRow;
import io.github.rj_4.spendcairn.collection.model.CollectionSection;
import io.github.rj_4.spendcairn.collection.repository.CollectionRepository;
import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.common.UserTransaction;
import io.github.rj_4.spendcairn.reporting.model.CollectionAmounts;
import io.github.rj_4.spendcairn.reporting.model.CollectionsInPeriod;
import io.github.rj_4.spendcairn.reporting.model.DateRange;
import io.github.rj_4.spendcairn.reporting.model.DescriptionSearch;
import io.github.rj_4.spendcairn.reporting.service.PeriodResolver;
import io.github.rj_4.spendcairn.reporting.service.ReportingService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * The rules of the list of collections (COL-5 to COL-9). The periods come from {@link PeriodResolver}, and
 * the amounts from {@link ReportingService}: this class adds up nothing. The list has no pages, because a
 * user has at most 200.
 */
@Service
public class CollectionListService {

    /** The periods of this list (COL-5). */
    private static final Set<String> PERIODS = Set.of("CURRENT_YEAR", "CUSTOM", "ALL_TIME");

    private final PeriodResolver periodResolver;
    private final ReportingService reportingService;
    private final CollectionRepository collectionRepository;
    private final UserTransaction userTransaction;

    /**
     * Creates the service.
     *
     * @param periodResolver       turns the period into two days
     * @param reportingService     adds up the collections
     * @param collectionRepository reads the collections
     * @param userTransaction      runs the database work for one user
     *
     * Throws no exceptions.
     */
    CollectionListService(PeriodResolver periodResolver, ReportingService reportingService,
            CollectionRepository collectionRepository, UserTransaction userTransaction) {
        this.periodResolver = periodResolver;
        this.reportingService = reportingService;
        this.collectionRepository = collectionRepository;
        this.userTransaction = userTransaction;
    }

    /**
     * Gives the collections of a user of a period: in a year or custom dates those with an expense in them
     * (COL-6), and in all time every one, also the empty ones (COL-7).
     *
     * @param userId  the user of the session
     * @param request what the caller sent
     * @return the collections in the order asked for (COL-8), whose names match the search (COL-9)
     * @throws ApiException 400 {@code INVALID_REQUEST} if the period, a date, {@code back}, the order or the
     *                      search is refused. The text of the refusal repeats nothing.
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public CollectionList list(UUID userId, CollectionListRequest request) {
        String period = request.period() == null ? "ALL_TIME" : request.period();
        if (!PERIODS.contains(period)) {
            throw refused("Not a known period.");
        }
        DateRange range = periodResolver.resolve(period, request.from(), request.to(), request.back());
        CollectionSort sort = sort(request.sort());
        DescriptionSearch search = DescriptionSearch.sent(request.search());
        boolean allTime = period.equals("ALL_TIME");

        List<ExpenseCollection> found = userTransaction.execute(userId,
                () -> collectionRepository.findByName(userId, search.patterns()));
        CollectionsInPeriod held = reportingService.collectionsInPeriod(userId, range);

        List<Entry> entries = found.stream()
                .map(collection -> entry(collection, held.amounts().get(collection.getId())))
                .filter(entry -> allTime || entry.inPeriod())
                .sorted(order(sort))
                .toList();
        boolean sectioned = allTime && (sort == CollectionSort.NEWEST || sort == CollectionSort.OLDEST);
        return new CollectionList(range.from(), range.to(), entries.size(), sectioned, held.expenseYears(),
                sections(entries, sectioned));
    }

    /**
     * Joins a collection with what it holds.
     *
     * @param collection the collection
     * @param amounts    what its expenses come to, or null if it has none
     * @return the entry of the list
     *
     * Throws no exceptions.
     */
    private static Entry entry(ExpenseCollection collection, CollectionAmounts amounts) {
        if (amounts == null) {
            return new Entry(new CollectionRow(collection.getId(), collection.getName(), 0, null, null,
                    BigDecimal.ZERO, null), collection.getCreatedAt(), false);
        }
        BigDecimal inPeriod = amounts.periodExpenseCount() < amounts.expenseCount()
                ? amounts.periodMyExpenseAmount() : null;
        return new Entry(new CollectionRow(collection.getId(), collection.getName(), amounts.expenseCount(),
                amounts.firstDate(), amounts.lastDate(), amounts.myExpenseAmount(), inPeriod),
                collection.getCreatedAt(), amounts.periodExpenseCount() > 0);
    }

    /**
     * Gives the order of the list. Empty collections come first. Equal ones are the one with the later
     * expense first in the orders by amount, then the one created last, then by ID.
     *
     * @param sort the order asked for
     * @return the comparison
     *
     * Throws no exceptions.
     */
    private static Comparator<Entry> order(CollectionSort sort) {
        Comparator<Entry> emptyFirst = Comparator.comparing(entry -> entry.row().lastDate() != null);
        Comparator<Entry> newestDate = Comparator.comparing((Entry entry) -> entry.row().lastDate(),
                Comparator.nullsFirst(Comparator.<LocalDate>reverseOrder()));
        Comparator<Entry> amount = Comparator.comparing(entry -> entry.row().myExpenseAmount());
        Comparator<Entry> asked = switch (sort) {
            case NEWEST -> newestDate;
            case OLDEST -> Comparator.comparing((Entry entry) -> entry.row().lastDate(),
                    Comparator.nullsFirst(Comparator.<LocalDate>naturalOrder()));
            case AMOUNT_HIGH -> amount.reversed().thenComparing(newestDate);
            case AMOUNT_LOW -> amount.thenComparing(newestDate);
        };
        return emptyFirst.thenComparing(asked)
                .thenComparing(Entry::createdAt, Comparator.reverseOrder())
                // As text, which orders as the database orders a UUID.
                .thenComparing(entry -> entry.row().id().toString());
    }

    /**
     * Splits the sorted list into its parts.
     *
     * @param entries   the collections, in order
     * @param sectioned whether they are separated by the year of their latest expense, with the empty ones
     *                  in a part of their own
     * @return the parts, none if there are no collections
     *
     * Throws no exceptions.
     */
    private static List<CollectionSection> sections(List<Entry> entries, boolean sectioned) {
        Map<Integer, List<CollectionRow>> parts = new LinkedHashMap<>();
        for (Entry entry : entries) {
            LocalDate last = entry.row().lastDate();
            Integer year = sectioned && last != null ? last.getYear() : null;
            parts.computeIfAbsent(year, each -> new ArrayList<>()).add(entry.row());
        }
        return parts.entrySet().stream()
                .map(part -> new CollectionSection(part.getKey(), part.getValue()))
                .toList();
    }

    /**
     * Reads the order, written exactly as its code.
     *
     * @param code what was sent, or null
     * @return the order, or {@link CollectionSort#NEWEST} if none was sent
     * @throws ApiException 400 {@code INVALID_REQUEST} if it is not the code of an order
     */
    private static CollectionSort sort(String code) {
        if (code == null) {
            return CollectionSort.NEWEST;
        }
        try {
            return CollectionSort.valueOf(code);
        } catch (IllegalArgumentException unknown) {
            throw refused("Not a known order.");
        }
    }

    /**
     * Makes the refusal of a parameter.
     *
     * @param detail a fixed sentence, which repeats nothing that was sent
     * @return the refusal
     *
     * Throws no exceptions.
     */
    private static ApiException refused(String detail) {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", detail);
    }

    /**
     * A collection with what the order and the filter need.
     *
     * @param row       what the list gives
     * @param createdAt when the collection was created
     * @param inPeriod  whether it has an expense in the period
     */
    private record Entry(CollectionRow row, Instant createdAt, boolean inPeriod) {
    }
}
