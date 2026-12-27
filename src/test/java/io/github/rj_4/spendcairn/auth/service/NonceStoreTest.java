package io.github.rj_4.spendcairn.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.auth.MovableClock;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/** The one-time values of logins, with a clock that the test moves. */
class NonceStoreTest {

    private final MovableClock clock = new MovableClock();
    private final NonceStore nonceStore = new NonceStore(clock);

    /**
     * Checks that a value works once.
     *
     * @throws AssertionError if it works twice, or not at all
     */
    @Test
    void auth1AValueWorksOnce() {
        String nonce = nonceStore.create();

        assertThat(nonceStore.consume(nonce)).isTrue();
        assertThat(nonceStore.consume(nonce)).isFalse();
    }

    /**
     * Checks that a value the store did not make does not work, nor does none.
     *
     * @throws AssertionError if one works
     */
    @Test
    void auth1AnUnknownValueDoesNotWork() {
        nonceStore.create();

        assertThat(nonceStore.consume("made-up-nonce")).isFalse();
        assertThat(nonceStore.consume(null)).isFalse();
    }

    /**
     * Checks that a value works until just before 5 minutes, and not from then on.
     *
     * @throws AssertionError if the limit is elsewhere
     */
    @Test
    void auth1AValueIsValidForFiveMinutes() {
        String early = nonceStore.create();
        String late = nonceStore.create();

        clock.move(Duration.ofMinutes(5).minusMillis(1));
        assertThat(nonceStore.consume(early)).isTrue();

        clock.move(Duration.ofMillis(1));
        assertThat(nonceStore.consume(late)).isFalse();
    }

    /**
     * Checks that the store does not grow past its limit: the oldest value goes, the others stay.
     *
     * @throws AssertionError if the oldest still works, or a newer one does not
     */
    @Test
    void auth1TheStoreIsBounded() {
        String oldest = nonceStore.create();
        String secondOldest = nonceStore.create();
        for (int i = 2; i < NonceStore.CAPACITY; i++) {
            nonceStore.create();
        }
        String newest = nonceStore.create();

        assertThat(nonceStore.consume(oldest)).isFalse();
        assertThat(nonceStore.consume(secondOldest)).isTrue();
        assertThat(nonceStore.consume(newest)).isTrue();
    }
}
