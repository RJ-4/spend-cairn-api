package io.github.rj_4.spendcairn.user.entity;

import jakarta.persistence.Embeddable;

/**
 * What names one login: the primary key of {@code user_identity}.
 *
 * @param provider the kind of login, such as GOOGLE
 * @param subject  the provider's permanent ID of the user
 */
@Embeddable
public record UserIdentityKey(String provider, String subject) {
}
