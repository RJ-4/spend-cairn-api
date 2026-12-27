package io.github.rj_4.spendcairn.auth.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.rj_4.spendcairn.auth.MovableClock;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/** The counting of requests (LIM-1), with a clock that the tests move. */
class RateLimiterTest {

    private static final Duration SECOND = Duration.ofSeconds(1);

    private final MovableClock clock = new MovableClock();
    private final RateLimiter rateLimiter = new RateLimiter(clock);

    /**
     * Checks that 100 requests pass and the next one must wait a minute.
     *
     * @throws AssertionError if the limit is elsewhere
     */
    @Test
    void lim1TheHundredthRequestPassesAndTheNextIsRefused() {
        for (int request = 1; request <= 100; request++) {
            assertThat(rateLimiter.admit("caller")).as("request %d", request).isEmpty();
        }

        assertThat(rateLimiter.admit("caller")).contains(Duration.ofMinutes(1));
    }

    /**
     * Checks that each request counts for one minute from when it was made, so that no minute holds
     * more than 100.
     *
     * @throws AssertionError if the window does not slide
     */
    @Test
    void lim1EachRequestCountsForOneMinute() {
        admit("caller", 50);
        clock.move(Duration.ofSeconds(30));
        admit("caller", 50);

        clock.move(Duration.ofSeconds(30).minusMillis(1));
        assertThat(rateLimiter.admit("caller")).contains(Duration.ofMillis(1));

        clock.move(Duration.ofMillis(1));
        admit("caller", 50);
        assertThat(rateLimiter.admit("caller")).contains(Duration.ofSeconds(30));
    }

    /**
     * Checks that refused requests are not counted, so that a caller who keeps asking gets in again.
     *
     * @throws AssertionError if the caller stays refused
     */
    @Test
    void lim1RefusedRequestsDoNotCount() {
        admit("caller", 100);
        for (int second = 1; second < 60; second++) {
            clock.move(SECOND);
            assertThat(rateLimiter.admit("caller")).isPresent();
        }

        clock.move(SECOND);

        admit("caller", 100);
    }

    /**
     * Checks that one caller's requests do not count for another.
     *
     * @throws AssertionError if the second caller is refused
     */
    @Test
    void lim1EachCallerHasItsOwnCount() {
        admit("first", 100);

        assertThat(rateLimiter.admit("second")).isEmpty();
    }

    /**
     * Checks that the store holds a limited number of callers: when more come, the one who has been
     * quiet for the longest is forgotten, and new callers are still let in.
     *
     * @throws AssertionError if the first caller is still counted, or a new one is refused
     */
    @Test
    void lim1AFullStoreForgetsTheQuietestCaller() {
        admit("quiet", 100);

        for (int caller = 0; caller < RateLimiter.CAPACITY; caller++) {
            assertThat(rateLimiter.admit("caller " + caller)).isEmpty();
        }

        admit("quiet", 100);
    }

    /**
     * Checks that a caller who keeps asking while many others come stays refused.
     *
     * @throws AssertionError if the caller is let in again
     */
    @Test
    void lim1ABusyCallerIsNotForgotten() {
        admit("busy", 100);

        for (int caller = 0; caller < 2 * RateLimiter.CAPACITY; caller++) {
            rateLimiter.admit("caller " + caller);
            if (caller % 1000 == 0) {
                assertThat(rateLimiter.admit("busy")).isPresent();
            }
        }

        assertThat(rateLimiter.admit("busy")).isPresent();
    }

    /**
     * Checks that a missing caller is a mistake of the program and not a shared count.
     *
     * @throws AssertionError if nothing is thrown
     */
    @Test
    void lim1ACallerMustBeNamed() {
        assertThatThrownBy(() -> rateLimiter.admit(null)).isInstanceOf(NullPointerException.class);
    }

    /**
     * Makes requests of a caller that must all pass.
     *
     * @param caller who makes them
     * @param times  how many
     * @throws AssertionError if one is refused
     */
    private void admit(String caller, int times) {
        for (int request = 0; request < times; request++) {
            assertThat(rateLimiter.admit(caller)).isEmpty();
        }
    }
}
