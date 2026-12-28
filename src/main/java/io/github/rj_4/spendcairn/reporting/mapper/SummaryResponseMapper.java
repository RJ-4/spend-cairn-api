package io.github.rj_4.spendcairn.reporting.mapper;

import io.github.rj_4.spendcairn.common.AmountText;
import io.github.rj_4.spendcairn.reporting.dto.response.CategoryAmountResponse;
import io.github.rj_4.spendcairn.reporting.dto.response.SummaryResponse;
import io.github.rj_4.spendcairn.reporting.dto.response.SummaryTotalsResponse;
import io.github.rj_4.spendcairn.reporting.model.CategoryAmount;
import io.github.rj_4.spendcairn.reporting.model.Summary;
import io.github.rj_4.spendcairn.reporting.model.Totals;
import java.math.BigDecimal;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;

/**
 * Turns the home summary into the answer of the API. MapStruct writes the code, and writes every amount
 * with {@link #text}.
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING)
public interface SummaryResponseMapper {

    /**
     * Turns the summary into its answer.
     *
     * @param summary the summary
     * @return the answer
     * @throws ArithmeticException if an amount has more than 2 decimals
     */
    SummaryResponse response(Summary summary);

    /**
     * Turns the totals into their part of the answer.
     *
     * @param totals the totals
     * @return the answer
     * @throws ArithmeticException if an amount has more than 2 decimals
     */
    SummaryTotalsResponse totals(Totals totals);

    /**
     * Turns the amount of one category into its part of the answer.
     *
     * @param category the amount of the category
     * @return the answer
     * @throws ArithmeticException if the amount has more than 2 decimals
     */
    CategoryAmountResponse category(CategoryAmount category);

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
