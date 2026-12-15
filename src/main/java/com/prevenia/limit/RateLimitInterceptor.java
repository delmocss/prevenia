package com.prevenia.limit;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Aplica el límite diario por IP a las preguntas. Cuenta todo intento que llega al endpoint, también los
 * inválidos: son baratos pero no gratis, y así no se puede sondear sin gastar cupo.
 */
@Component
public class RateLimitInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(RateLimitInterceptor.class);
    static final String LIMIT_MESSAGE =
            "Has alcanzado el límite de preguntas de hoy. Vuelve a intentarlo mañana.";

    private final DailyRateLimiter limiter;
    private final RateLimitProperties properties;

    public RateLimitInterceptor(DailyRateLimiter limiter, RateLimitProperties properties) {
        this.limiter = limiter;
        this.properties = properties;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        // Una respuesta en streaming termina con un segundo despacho (ASYNC) por el mismo interceptor:
        // la pregunta ya se contó al llegar, y contarla otra vez gastaría el doble de cupo.
        if (request.getDispatcherType() == DispatcherType.ASYNC) {
            return true;
        }
        String client = clientOf(request);
        DailyRateLimiter.Decision decision = limiter.tryAcquire(client);
        response.setHeader("X-RateLimit-Limit", String.valueOf(decision.limit()));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(decision.remaining()));
        if (decision.allowed()) {
            return true;
        }
        log.warn("Límite diario alcanzado para {}", client);
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(decision.retryAfterSeconds()));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"error\":\"" + LIMIT_MESSAGE + "\"}");
        return false;
    }

    private String clientOf(HttpServletRequest request) {
        if (properties.trustForwardedHeader()) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                return forwarded.split(",")[0].trim(); // la primera IP es la del cliente original
            }
        }
        return request.getRemoteAddr();
    }
}
