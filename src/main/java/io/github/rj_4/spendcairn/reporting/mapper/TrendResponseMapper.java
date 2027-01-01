package io.github.rj_4.spendcairn.reporting.mapper;

import io.github.rj_4.spendcairn.common.AmountText;
import io.github.rj_4.spendcairn.reporting.dto.response.AmountsResponse;
import io.github.rj_4.spendcairn.reporting.dto.response.DayAmountsResponse;
import io.github.rj_4.spendcairn.reporting.dto.response.MonthAmountsResponse;
import io.github.rj_4.spendcairn.reporting.dto.response.TrendResponse;
import io.github.rj_4.spendcairn.reporting.model.DayAmounts;
import io.github.rj_4.spendcairn.reporting.model.MonthAmounts;
import io.github.rj_4.spendcairn.reporting.model.Trend;
import io.github.rj_4.spendcairn.reporting.model.ViewAmounts;
import java.math.BigDecimal;
import java.time.YearMonth;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;

/**
 * Turns the trend into the answer of the API. MapStruct writes the code, and writes every amount with
 * {@link #text} and every month with {@link #monthText}.
 */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING)
public interface TrendResponseMapper {

    /**
     * Turns the trend into its answer.
     *
     * @param trend the trend
     * @return the answer
     * @throws ArithmeticException if an amount has more than 2 decimals
     */
    TrendResponse response(Trend trend);

    /**
     * Turns one day into its part of the answer.
     *
     * @param day the day
     * @return the answer
     * @throws ArithmeticException if an amount has more than 2 decimals
     */
    DayAmountsResponse day(DayAmounts day);

    /**
     * Turns one month into its part of the answer.
     *
     * @param month the month
     * @return the answer
     * @throws ArithmeticException if an amount has more than 2 decimals
     */
    MonthAmountsResponse month(MonthAmounts month);

    /**
     * Turns a total into its part of the answer.
     *
     * @param amounts the total
     * @return the answer
     * @throws ArithmeticException if an amount has more than 2 decimals
     */
    AmountsResponse totals(ViewAmounts amounts);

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
     * Writes a month.
     *
     * @param month the month, of a year of 4 digits
     * @return the text, such as {@code 2026-01}
     *
     * Throws no exceptions.
     */
    default String monthText(YearMonth month) {
        return month.toString();
    }
}
