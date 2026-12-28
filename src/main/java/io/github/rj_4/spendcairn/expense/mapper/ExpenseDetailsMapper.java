package io.github.rj_4.spendcairn.expense.mapper;

import io.github.rj_4.spendcairn.expense.entity.Expense;
import io.github.rj_4.spendcairn.expense.model.ExpenseDetails;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;

/** Copies a stored expense into what the services of this module give. MapStruct writes the code. */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING)
public interface ExpenseDetailsMapper {

    /**
     * Copies a stored expense.
     *
     * @param expense the row
     * @return its values
     *
     * Throws no exceptions.
     */
    @Mapping(target = "date", source = "expenseDate")
    ExpenseDetails details(Expense expense);
}
