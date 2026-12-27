package io.github.rj_4.spendcairn.auth.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * The limit of requests (LIM-1): a caller may make 100 in any minute. The window slides: each request
 * counts for one minute from the moment it was made. A refused request does not count, so a caller who
 * keeps asking gets in again when the oldest request has left the window.
 *
 * <p>The counts are in memory only, so a restart forgets them. The number of callers is limited, so
 * that requests from many addresses cannot fill the memory: when it is full, the caller who has been
 * quiet for the longest is forgotten, and may start again from 0. A new caller is never refused because
 * the memory is full. With 100 times of each caller it holds about 30 MB at most.
 */
@Component
class RateLimiter {

    static final int LIMIT = 100;
    static final Duration WINDOW = Duration.ofMinutes(1);
    static final int CAPACITY = 10_000;

    private final Clock clock;

    /**
     * When each caller's counted requests were made, oldest first. The callers are kept in the order
     * of their last request. Guarded by this object.
     */
    private final Map<String, Deque<Instant>> callers = new LinkedHashMap<>(16, 0.75f, true) {
        /**
         * Forgets the caller who has been quiet for the longest when a new one makes the store too large.
         *
         * @param eldest the entry of that caller
         * @return true if it must go
         *
         * Throws no exceptions.
         */
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Deque<Instant>> eldest) {
            return size() > CAPACITY;
        }
    };

    /**
     * Creates a limiter that has counted nothing.
     *
     * @param clock tells the time
     *
     * Throws no exceptions.
     */
    RateLimiter(Clock clock) {
        this.clock = clock;
    }

    /**
     * Counts a request, if the caller may make one now.
     *
     * @param caller who makes it, such as a user or an address
     * @return empty if the request may go on, otherwise how long the caller must wait, more than 0
     * @throws NullPointerException if {@code caller} is null
     */
    synchronized Optional<Duration> admit(String caller) {
        Instant now = clock.instant();
        Instant windowStart = now.minus(WINDOW);
        Deque<Instant> times = callers.computeIfAbsent(Objects.requireNonNull(caller), name -> new ArrayDeque<>());
        while (!times.isEmpty() && !times.peekFirst().isAfter(windowStart)) {
            times.removeFirst();
        }
        if (times.size() < LIMIT) {
            times.addLast(now);
            return Optional.empty();
        }
        return Optional.of(Duration.between(windowStart, times.peekFirst()));
    }
}
