package io.github.rj_4.spendcairn.reporting.mapper;

import io.github.rj_4.spendcairn.common.AmountText;
import io.github.rj_4.spendcairn.reporting.dto.response.CategoryChangeResponse;
import io.github.rj_4.spendcairn.reporting.dto.response.ComparisonResponse;
import io.github.rj_4.spendcairn.reporting.dto.response.ComparisonViewResponse;
import io.github.rj_4.spendcairn.reporting.model.CategoryChange;
import io.github.rj_4.spendcairn.reporting.model.Comparison;
import io.github.rj_4.spendcairn.reporting.model.ComparisonView;
import java.math.BigDecimal;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.Named;

/**
 * Turns the comparison into the answer of the API. MapStruct writes the code, and writes every amount
 * with {@link #text} and every percentage with {@link #percentageText}.
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING)
public interface ComparisonResponseMapper {

    /**
     * Turns the comparison into its answer.
     *
     * @param comparison the comparison
     * @return the answer
     * @throws ArithmeticException if an amount has more than 2 decimals
     */
    ComparisonResponse response(Comparison comparison);

    /**
     * Turns one view into its part of the answer.
     *
     * @param view the view
     * @return the answer
     * @throws ArithmeticException if an amount has more than 2 decimals
     */
    @Mapping(target = "percentage", qualifiedByName = "percentage")
    ComparisonViewResponse view(ComparisonView view);

    /**
     * Turns one category into its part of the answer.
     *
     * @param category the category
     * @return the answer
     * @throws ArithmeticException if an amount has more than 2 decimals
     */
    @Mapping(target = "percentage", qualifiedByName = "percentage")
    CategoryChangeResponse category(CategoryChange category);

    /**
     * Writes an amount as {@link AmountText} does: with exactly 2 decimals, never rounded.
     *
     * @param amount the amount
     * @return the text, such as {@code -500.00}
     * @throws ArithmeticException if the amount has more than 2 decimals
     */
    default String text(BigDecimal amount) {
        return AmountText.of(amount);
    }

    /**
     * Writes a percentage, which the service has already rounded.
     *
     * @param percentage the percentage, or null if there is none
     * @return the text with its decimals, such as {@code -8.4}, or null
     *
     * Throws no exceptions.
     */
    @Named("percentage")
    default String percentageText(BigDecimal percentage) {
        return percentage == null ? null : percentage.toPlainString();
    }
}
