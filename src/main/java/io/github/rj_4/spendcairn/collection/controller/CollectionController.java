package io.github.rj_4.spendcairn.collection.controller;

import io.github.rj_4.spendcairn.collection.dto.request.CollectionAddRequest;
import io.github.rj_4.spendcairn.collection.dto.request.CollectionListRequest;
import io.github.rj_4.spendcairn.collection.dto.request.CollectionRenameRequest;
import io.github.rj_4.spendcairn.collection.dto.response.CollectionCountResponse;
import io.github.rj_4.spendcairn.collection.dto.response.CollectionListResponse;
import io.github.rj_4.spendcairn.collection.dto.response.CollectionResponse;
import io.github.rj_4.spendcairn.collection.mapper.CollectionResponseMapper;
import io.github.rj_4.spendcairn.collection.model.AddedCollection;
import io.github.rj_4.spendcairn.collection.model.NamedCollection;
import io.github.rj_4.spendcairn.collection.service.CollectionListService;
import io.github.rj_4.spendcairn.collection.service.CollectionService;
import io.github.rj_4.spendcairn.common.AmountText;
import io.github.rj_4.spendcairn.reporting.model.CollectionCount;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The endpoints of the collections (design section 4, "Collections"). */
@RestController
@RequestMapping("/api/v1/collections")
class CollectionController {

    private final CollectionService collectionService;
    private final CollectionListService collectionListService;
    private final CollectionResponseMapper collectionResponseMapper;

    /**
     * Creates the controller.
     *
     * @param collectionService        holds the rules of one collection
     * @param collectionListService    holds the rules of the list
     * @param collectionResponseMapper turns what the services give into answers
     *
     * Throws no exceptions.
     */
    CollectionController(CollectionService collectionService, CollectionListService collectionListService,
            CollectionResponseMapper collectionResponseMapper) {
        this.collectionService = collectionService;
        this.collectionListService = collectionListService;
        this.collectionResponseMapper = collectionResponseMapper;
    }

    /**
     * {@code GET /api/v1/collections}: lists the collections of the user of the session for a period, with
     * their totals (COL-5 to COL-9). Parameters that it does not know are ignored.
     *
     * @param userId  the user of the session
     * @param request the parameters of the address, as {@link CollectionListRequestResolver} reads them
     * @return the list
     * @throws io.github.rj_4.spendcairn.common.ApiException as {@link CollectionListService#list} says
     * @throws org.springframework.dao.DataAccessException   if the database cannot be read
     */
    @GetMapping
    CollectionListResponse list(@AuthenticationPrincipal UUID userId, CollectionListRequest request) {
        return collectionResponseMapper.list(collectionListService.list(userId, request));
    }

    /**
     * {@code POST /api/v1/collections}: adds a collection of the user of the session.
     *
     * @param userId  the user of the session
     * @param request the ID and the name
     * @return the stored collection, with 201 if this request stored it and 200 if it repeated an earlier one
     * @throws io.github.rj_4.spendcairn.common.ApiException as {@link CollectionService#add} says
     * @throws org.springframework.dao.DataAccessException   if the database cannot be read or written
     */
    @PostMapping
    ResponseEntity<CollectionResponse> add(@AuthenticationPrincipal UUID userId,
            @RequestBody CollectionAddRequest request) {
        AddedCollection added = collectionService.add(userId, request);
        HttpStatus status = added.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(response(userId, added.collection()));
    }

    /**
     * {@code GET /api/v1/collections/{id}}: gives one collection of the user of the session.
     *
     * @param userId the user of the session
     * @param id     the ID of the collection, as the address has it
     * @return the collection
     * @throws io.github.rj_4.spendcairn.common.ApiException as {@link CollectionService#get} says
     * @throws org.springframework.dao.DataAccessException   if the database cannot be read
     */
    @GetMapping("/{id}")
    CollectionResponse get(@AuthenticationPrincipal UUID userId, @PathVariable String id) {
        return response(userId, collectionService.get(userId, id));
    }

    /**
     * {@code PATCH /api/v1/collections/{id}}: renames a collection of the user of the session (COL-3).
     *
     * @param userId  the user of the session
     * @param id      the ID of the collection, as the address has it
     * @param request the new name
     * @return the collection after the rename
     * @throws io.github.rj_4.spendcairn.common.ApiException as {@link CollectionService#rename} says
     * @throws org.springframework.dao.DataAccessException   if the database cannot be read or written
     */
    @PatchMapping("/{id}")
    CollectionResponse rename(@AuthenticationPrincipal UUID userId, @PathVariable String id,
            @RequestBody CollectionRenameRequest request) {
        return response(userId, collectionService.rename(userId, id, request));
    }

    /**
     * {@code DELETE /api/v1/collections/{id}}: removes a collection of the user of the session. Its
     * expenses stay (COL-3).
     *
     * @param userId the user of the session
     * @param id     the ID of the collection, as the address has it
     * @throws io.github.rj_4.spendcairn.common.ApiException as {@link CollectionService#delete} says
     * @throws org.springframework.dao.DataAccessException   if the database cannot be written
     */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal UUID userId, @PathVariable String id) {
        collectionService.delete(userId, id);
    }

    /**
     * {@code PUT /api/v1/collections/{id}/expenses/{expenseId}}: puts an expense in a collection (COL-11).
     *
     * @param userId    the user of the session
     * @param id        the ID of the collection, as the address has it
     * @param expenseId the ID of the expense, as the address has it
     * @return how many expenses the collection has and their sum
     * @throws io.github.rj_4.spendcairn.common.ApiException as {@link CollectionService#putExpense} says
     * @throws org.springframework.dao.DataAccessException   if the database cannot be read or written
     */
    @PutMapping("/{id}/expenses/{expenseId}")
    CollectionCountResponse putExpense(@AuthenticationPrincipal UUID userId, @PathVariable String id,
            @PathVariable String expenseId) {
        return response(collectionService.putExpense(userId, id, expenseId));
    }

    /**
     * {@code DELETE /api/v1/collections/{id}/expenses/{expenseId}}: takes an expense out of a collection
     * (COL-11).
     *
     * @param userId    the user of the session
     * @param id        the ID of the collection, as the address has it
     * @param expenseId the ID of the expense, as the address has it
     * @return how many expenses the collection has and their sum
     * @throws io.github.rj_4.spendcairn.common.ApiException as {@link CollectionService#removeExpense} says
     * @throws org.springframework.dao.DataAccessException   if the database cannot be read or written
     */
    @DeleteMapping("/{id}/expenses/{expenseId}")
    CollectionCountResponse removeExpense(@AuthenticationPrincipal UUID userId, @PathVariable String id,
            @PathVariable String expenseId) {
        return response(collectionService.removeExpense(userId, id, expenseId));
    }

    /**
     * Turns what a collection holds into its answer.
     *
     * @param count the number and the sum
     * @return the answer
     *
     * Throws no exceptions.
     */
    private static CollectionCountResponse response(CollectionCount count) {
        return new CollectionCountResponse(count.expenseCount(), AmountText.of(count.myExpenseAmount()));
    }

    /**
     * Turns a collection into its answer, with what it holds.
     *
     * @param userId     the user of the session
     * @param collection the collection
     * @return the answer
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    private CollectionResponse response(UUID userId, NamedCollection collection) {
        return collectionResponseMapper.response(collectionService.details(userId, collection));
    }
}
