package io.github.rj_4.spendcairn.expense.mapper;

import io.github.rj_4.spendcairn.collection.model.NamedCollection;
import io.github.rj_4.spendcairn.common.AmountText;
import io.github.rj_4.spendcairn.expense.dto.response.ExpenseCollectionResponse;
import io.github.rj_4.spendcairn.expense.dto.response.DayTotalResponse;
import io.github.rj_4.spendcairn.expense.dto.response.ExpenseListResponse;
import io.github.rj_4.spendcairn.expense.dto.response.ExpenseResponse;
import io.github.rj_4.spendcairn.expense.dto.response.TotalsResponse;
import io.github.rj_4.spendcairn.expense.model.ExpenseDetails;
import io.github.rj_4.spendcairn.expense.model.ExpensePage;
import io.github.rj_4.spendcairn.reporting.model.DayTotal;
import io.github.rj_4.spendcairn.reporting.model.Totals;
import java.math.BigDecimal;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;

/**
 * Turns what the services give into the answers of the API. MapStruct writes the code, and writes
 * every amount with {@link #text}.
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING)
public interface ExpenseResponseMapper {

    /**
     * Turns a stored expense into its answer.
     *
     * @param expense the expense
     * @return the answer
     * @throws ArithmeticException if an amount has more than 2 decimals, which the database refuses
     */
    ExpenseResponse response(ExpenseDetails expense);

    /**
     * Copies a collection that an expense is in.
     *
     * @param collection the collection
     * @return its ID and name
     *
     * Throws no exceptions.
     */
    ExpenseCollectionResponse collection(NamedCollection collection);

    /**
     * Turns the totals into their part of an answer.
     *
     * @param totals the totals
     * @return the answer
     * @throws ArithmeticException if an amount has more than 2 decimals
     */
    TotalsResponse totals(Totals totals);

    /**
     * Turns the total of one day into its part of an answer.
     *
     * @param day the total
     * @return the answer
     * @throws ArithmeticException if the amount has more than 2 decimals
     */
    DayTotalResponse day(DayTotal day);

    /**
     * Turns a page of the list into its answer.
     *
     * @param page the page
     * @return the answer
     * @throws ArithmeticException if an amount has more than 2 decimals
     */
    ExpenseListResponse list(ExpensePage page);

    /**
     * Writes an amount as {@link AmountText} does: with exactly 2 decimals, never rounded.
     *
     * @param amount the amount
     * @return the text, such as {@code 500.00}
     * @throws ArithmeticException if the amount has more than 2 decimals
     */
    default String text(BigDecimal amount) {
        return AmountText.of(amount);
    }
}
