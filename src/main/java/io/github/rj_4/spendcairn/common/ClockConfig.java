package io.github.rj_4.spendcairn.common;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The clock of the application. Code that depends on the time asks it, so that tests can replace it. */
@Configuration
public class ClockConfig {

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
