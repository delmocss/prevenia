package com.prevenia.limit;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Límite diario de preguntas por IP.
 *
 * @param requestsPerDay        preguntas permitidas por IP y día
 * @param trustForwardedHeader  si es true, la IP se lee de {@code X-Forwarded-For}. Solo activarlo detrás de un
 *                              proxy propio que sobrescriba la cabecera: si no, cualquiera puede falsearla
 * @param zone                  zona horaria cuyo medianoche reinicia el contador
 * @param maxTrackedClients     tope de IPs recordadas a la vez, para que el contador no crezca sin límite
 */
@Validated
@ConfigurationProperties(prefix = "prevenia.rate-limit")
public record RateLimitProperties(
        @DefaultValue("30") @Min(1) int requestsPerDay,
        @DefaultValue("false") boolean trustForwardedHeader,
        @DefaultValue("Europe/Madrid") String zone,
        @DefaultValue("100000") @Min(1) int maxTrackedClients) {
}
