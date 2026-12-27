package io.github.rj_4.spendcairn.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** A clock that stands still until a test moves it. */
public final class MovableClock extends Clock {

    /** Where the clock starts. */
    static final Instant START = Instant.parse("2026-01-15T10:00:00Z");

    private volatile Instant now = START;

    /**
     * Moves the clock forward.
     *
     * @param time how far
     * @throws ArithmeticException if the result is out of range
     */
    public void move(Duration time) {
        now = now.plus(time);
    }

    /**
     * Sets the clock to a time.
     *
     * @param time the time it then tells
     *
     * Throws no exceptions.
     */
    public void moveTo(Instant time) {
        now = time;
    }

    /**
     * Puts the clock back to where it started.
     *
     * Throws no exceptions.
     */
    void reset() {
        now = START;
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
     * Is not needed by the tests.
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
