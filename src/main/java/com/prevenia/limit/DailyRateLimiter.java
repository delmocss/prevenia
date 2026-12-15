package com.prevenia.limit;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Cuenta cuántas preguntas hace cada cliente (IP) en el día y rechaza al pasar el límite.
 * <p>
 * Guarda todo en memoria: vale para una instancia, que es el caso de esta demo. Con varias instancias
 * habría que mover el contador a un almacén compartido (Redis, por ejemplo). Al cambiar de día se borra todo,
 * así que no hace falta una tarea de limpieza.
 */
@Component
public class DailyRateLimiter {

    /** @param retryAfterSeconds segundos hasta que el contador se reinicia (medianoche de la zona configurada) */
    public record Decision(boolean allowed, int limit, int remaining, long retryAfterSeconds) {
    }

    private final Clock clock;
    private final RateLimitProperties properties;
    private final ZoneId zone;
    private final Map<String, Integer> countsByClient = new HashMap<>();
    private LocalDate currentDay;

    public DailyRateLimiter(Clock clock, RateLimitProperties properties) {
        this.clock = clock;
        this.properties = properties;
        this.zone = ZoneId.of(properties.zone());
    }

    /** Intenta consumir una pregunta del cupo de {@code client}. */
    public synchronized Decision tryAcquire(String client) {
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(zone));
        if (!now.toLocalDate().equals(currentDay)) {
            countsByClient.clear();
            currentDay = now.toLocalDate();
        }
        long retryAfter = Math.max(1, Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay(zone))
                .getSeconds());
        int limit = properties.requestsPerDay();
        int used = countsByClient.getOrDefault(client, 0);

        boolean tableFull = !countsByClient.containsKey(client)
                && countsByClient.size() >= properties.maxTrackedClients();
        if (used >= limit || tableFull) {
            return new Decision(false, limit, 0, retryAfter);
        }
        countsByClient.put(client, used + 1);
        return new Decision(true, limit, limit - used - 1, retryAfter);
    }
}
