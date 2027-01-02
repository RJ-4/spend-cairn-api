package io.github.rj_4.spendcairn.collection.mapper;

import io.github.rj_4.spendcairn.collection.dto.response.CollectionCategoryResponse;
import io.github.rj_4.spendcairn.collection.dto.response.CollectionListResponse;
import io.github.rj_4.spendcairn.collection.dto.response.CollectionResponse;
import io.github.rj_4.spendcairn.collection.dto.response.CollectionRowResponse;
import io.github.rj_4.spendcairn.collection.dto.response.CollectionSectionResponse;
import io.github.rj_4.spendcairn.collection.dto.response.CollectionTotalsResponse;
import io.github.rj_4.spendcairn.collection.model.CollectionDetails;
import io.github.rj_4.spendcairn.collection.model.CollectionList;
import io.github.rj_4.spendcairn.collection.model.CollectionRow;
import io.github.rj_4.spendcairn.collection.model.CollectionSection;
import io.github.rj_4.spendcairn.common.AmountText;
import io.github.rj_4.spendcairn.reporting.model.CategoryAmount;
import io.github.rj_4.spendcairn.reporting.model.Totals;
import java.math.BigDecimal;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;

/** Turns collections into their answers, with every amount as text with 2 decimals. */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING)
public interface CollectionResponseMapper {

    /**
     * Copies one collection.
     *
     * @param collection the collection
     * @return the answer
     *
     * Throws no exceptions.
     */
    CollectionResponse response(CollectionDetails collection);

    /**
     * Copies the list.
     *
     * @param list the list
     * @return the answer
     *
     * Throws no exceptions.
     */
    CollectionListResponse list(CollectionList list);

    /**
     * Copies a part of the list.
     *
     * @param section the part
     * @return its answer
     *
     * Throws no exceptions.
     */
    CollectionSectionResponse section(CollectionSection section);

    /**
     * Copies a collection of the list.
     *
     * @param row the collection
     * @return its answer
     *
     * Throws no exceptions.
     */
    CollectionRowResponse row(CollectionRow row);

    /**
     * Copies the totals.
     *
     * @param totals the totals
     * @return their answer
     *
     * Throws no exceptions.
     */
    CollectionTotalsResponse totals(Totals totals);

    /**
     * Copies the amount of a category.
     *
     * @param category the category and its amount
     * @return its answer
     *
     * Throws no exceptions.
     */
    CollectionCategoryResponse category(CategoryAmount category);

    /**
     * Writes an amount.
     *
     * @param amount the amount, or null if there is none to give
     * @return the amount with 2 decimals, or null
     *
     * Throws no exceptions.
     */
    default String text(BigDecimal amount) {
        return amount == null ? null : AmountText.of(amount);
    }
}
