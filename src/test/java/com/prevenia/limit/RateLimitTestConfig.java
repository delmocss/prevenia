package com.prevenia.limit;

import java.time.Clock;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Para los tests de la capa web ({@code @WebMvcTest}), que cargan el interceptor pero no sus dependencias.
 * Un cupo enorme para que no moleste en los tests que no hablan del límite.
 */
@TestConfiguration
public class RateLimitTestConfig {

    @Bean
    RateLimitProperties rateLimitProperties() {
        return new RateLimitProperties(1_000_000, false, "UTC", 1000);
    }

    @Bean
    DailyRateLimiter dailyRateLimiter(RateLimitProperties properties) {
        return new DailyRateLimiter(Clock.systemUTC(), properties);
    }
}
