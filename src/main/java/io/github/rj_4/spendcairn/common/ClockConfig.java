package io.github.rj_4.spendcairn.common;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The clock of the application. Code that depends on the time asks it, so that tests can replace it. */
@Configuration
public class ClockConfig {

    /** Where "today" is read, whatever the phone's settings (spec section 3.3). */
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    /**
     * Gives today's date in India.
     *
     * @param clock tells the time
     * @return the date in India at that time
     * @throws java.time.DateTimeException if the time is outside the years that a date can have
     */
    public static LocalDate todayInIndia(Clock clock) {
        return LocalDate.ofInstant(clock.instant(), INDIA);
    }

    /**
     * Gives the system's clock, in UTC.
     *
     * @return the clock
     *
     * Throws no exceptions.
     */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
