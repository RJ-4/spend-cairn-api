package io.github.rj_4.spendcairn.reporting.mapper;

import io.github.rj_4.spendcairn.common.AmountText;
import io.github.rj_4.spendcairn.reporting.dto.response.BreakdownResponse;
import io.github.rj_4.spendcairn.reporting.dto.response.BreakdownViewResponse;
import io.github.rj_4.spendcairn.reporting.dto.response.CategoryShareResponse;
import io.github.rj_4.spendcairn.reporting.model.Breakdown;
import io.github.rj_4.spendcairn.reporting.model.BreakdownView;
import io.github.rj_4.spendcairn.reporting.model.CategoryShare;
import java.math.BigDecimal;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.Named;

/**
 * Turns the breakdown into the answer of the API. MapStruct writes the code, and writes every amount
 * with {@link #text} and every percentage with {@link #percentageText}.
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING)
public interface BreakdownResponseMapper {

    /**
     * Turns the breakdown into its answer.
     *
     * @param breakdown the breakdown
     * @return the answer
     * @throws ArithmeticException if an amount has more than 2 decimals
     */
    BreakdownResponse response(Breakdown breakdown);

    /**
     * Turns one view into its part of the answer.
     *
     * @param view the view
     * @return the answer
     * @throws ArithmeticException if an amount has more than 2 decimals
     */
    BreakdownViewResponse view(BreakdownView view);

    /**
     * Turns one category into its part of the answer.
     *
     * @param category the category
     * @return the answer
     * @throws ArithmeticException if the amount has more than 2 decimals
     */
    @Mapping(target = "percentage", qualifiedByName = "percentage")
    CategoryShareResponse category(CategoryShare category);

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

    /**
     * Writes a percentage, which the service has already rounded.
     *
     * @param percentage the percentage
     * @return the text with its decimals, such as {@code 100.0}
     *
     * Throws no exceptions.
     */
    @Named("percentage")
    default String percentageText(BigDecimal percentage) {
        return percentage.toPlainString();
    }
}
