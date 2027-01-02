package io.github.rj_4.spendcairn.expense.mapper;

import io.github.rj_4.spendcairn.collection.model.NamedCollection;
import io.github.rj_4.spendcairn.expense.entity.Expense;
import io.github.rj_4.spendcairn.expense.model.ExpenseDetails;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;

/** Copies a stored expense into what the services of this module give. MapStruct writes the code. */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING)
public interface ExpenseDetailsMapper {

    /**
     * Copies a stored expense.
     *
     * @param collections the collections that the expense is in
     * @param expense the row
     * @return its values
     *
     * Throws no exceptions.
     */
    @Mapping(target = "date", source = "expense.expenseDate")
    @Mapping(target = "collections", source = "collections")
    ExpenseDetails details(Expense expense, List<NamedCollection> collections);
}
