package io.github.rj_4.spendcairn.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** The one-time values of logins, with a clock that the test moves. */
class NonceStoreTest {

    private final MovableClock clock = new MovableClock();
    private final NonceStore nonces = new NonceStore(clock);

    /**
     * Checks that a value works once.
     *
     * @throws AssertionError if it works twice, or not at all
     */
    @Test
    void auth1AValueWorksOnce() {
        String nonce = nonces.create();

        assertThat(nonces.consume(nonce)).isTrue();
        assertThat(nonces.consume(nonce)).isFalse();
    }

    /**
     * Checks that a value the store did not make does not work, nor does none.
     *
     * @throws AssertionError if one works
     */
    @Test
    void auth1AnUnknownValueDoesNotWork() {
        nonces.create();

        assertThat(nonces.consume("made-up-nonce")).isFalse();
        assertThat(nonces.consume(null)).isFalse();
    }

    /**
     * Checks that a value works until just before 5 minutes, and not from then on.
     *
     * @throws AssertionError if the limit is elsewhere
     */
    @Test
    void auth1AValueIsValidForFiveMinutes() {
        String early = nonces.create();
        String late = nonces.create();

        clock.move(Duration.ofMinutes(5).minusMillis(1));
        assertThat(nonces.consume(early)).isTrue();

        clock.move(Duration.ofMillis(1));
        assertThat(nonces.consume(late)).isFalse();
    }

    /**
     * Checks that the store does not grow past its limit: the oldest value goes, the others stay.
     *
     * @throws AssertionError if the oldest still works, or a newer one does not
     */
    @Test
    void auth1TheStoreIsBounded() {
        String oldest = nonces.create();
        String secondOldest = nonces.create();
        for (int i = 2; i < NonceStore.CAPACITY; i++) {
            nonces.create();
        }
        String newest = nonces.create();

        assertThat(nonces.consume(oldest)).isFalse();
        assertThat(nonces.consume(secondOldest)).isTrue();
        assertThat(nonces.consume(newest)).isTrue();
    }

    /** A clock that stands still until the test moves it. */
    private static final class MovableClock extends Clock {

        private Instant now = Instant.parse("2026-01-15T10:00:00Z");

        /**
         * Moves the clock forward.
         *
         * @param time how far
         * @throws ArithmeticException if the result is out of range
         */
        void move(Duration time) {
            now = now.plus(time);
        }

        /**
         * Tells the time of the test.
         *
         * @return the time
         *
         * Throws no exceptions.
         */
        @Override
        public Instant instant() {
            return now;
        }

        /**
         * Tells the zone of this clock.
         *
         * @return UTC
         *
         * Throws no exceptions.
         */
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        /**
         * Is not needed by these tests.
         *
         * @param zone ignored
         * @return this clock
         *
         * Throws no exceptions.
         */
        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
