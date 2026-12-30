package io.github.rj_4.spendcairn.user.dto.request;

/**
 * The request that changes the user's own profile.
 *
 * @param displayName the new name. It is an {@code Object}, so that what is not a string is refused and
 *                    not turned into one.
 */
public record ProfileEditRequest(Object displayName) {
}
