package com.prevenia.limit;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Reloj inyectable para que los tests puedan cambiar de día sin esperar.
 * Va en su propia clase: si estuviera en {@link WebConfig} habría un ciclo
 * (WebConfig necesita el interceptor, que necesita el limitador, que necesita el reloj).
 */
@Configuration
public class ClockConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
