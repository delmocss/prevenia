package com.prevenia.limit;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.prevenia.ask.AskController;
import com.prevenia.ask.AskResponse;
import com.prevenia.ask.AskService;
import com.prevenia.ask.StreamEvent;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** El límite diario visto desde fuera: respuestas HTTP reales del interceptor, con un cupo de 2. */
@WebMvcTest(AskController.class)
@Import(RateLimitWebTest.TwoPerDay.class)
class RateLimitWebTest {

    @TestConfiguration
    static class TwoPerDay {
        @Bean
        RateLimitProperties rateLimitProperties() {
            return new RateLimitProperties(2, false, "UTC", 1000);
        }

        @Bean
        DailyRateLimiter dailyRateLimiter(RateLimitProperties properties) {
            return new DailyRateLimiter(Clock.systemUTC(), properties);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AskService askService;

    private static RequestPostProcessor from(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    private org.springframework.test.web.servlet.ResultActions ask(String ip) throws Exception {
        return mockMvc.perform(post("/api/ask").with(from(ip))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"question\":\"¿Y esto?\"}"));
    }

    @Test
    void theThirdQuestionOfTheDayGetsA429WithRetryAfterAndAClearMessage() throws Exception {
        when(askService.ask(anyString())).thenReturn(new AskResponse("ok", List.of()));

        ask("10.0.0.1").andExpect(status().isOk()).andExpect(header().string("X-RateLimit-Remaining", "1"));
        ask("10.0.0.1").andExpect(status().isOk()).andExpect(header().string("X-RateLimit-Remaining", "0"));
        ask("10.0.0.1").andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.error").value(RateLimitInterceptor.LIMIT_MESSAGE));
    }

    @Test
    void aRejectedRequestNeverReachesTheService() throws Exception {
        when(askService.ask(anyString())).thenReturn(new AskResponse("ok", List.of()));
        ask("10.0.0.2");
        ask("10.0.0.2");
        org.mockito.Mockito.clearInvocations(askService);

        ask("10.0.0.2").andExpect(status().isTooManyRequests());

        verifyNoInteractions(askService);
    }

    @Test
    void anotherIpIsNotAffected() throws Exception {
        when(askService.ask(anyString())).thenReturn(new AskResponse("ok", List.of()));
        ask("10.0.0.3");
        ask("10.0.0.3");
        ask("10.0.0.3").andExpect(status().isTooManyRequests());

        ask("10.0.0.4").andExpect(status().isOk());
    }

    @Test
    void theForwardedHeaderIsIgnoredUnlessTrusted() throws Exception {
        when(askService.ask(anyString())).thenReturn(new AskResponse("ok", List.of()));
        // trust-forwarded-header=false: cambiar la cabecera no da cupo nuevo
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/ask").with(from("10.0.0.5")).header("X-Forwarded-For", "8.8.8." + i)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"¿Y esto?\"}"));
        }

        mockMvc.perform(post("/api/ask").with(from("10.0.0.5")).header("X-Forwarded-For", "8.8.8.99")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"¿Y esto?\"}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void aStreamedQuestionConsumesOnlyOneUnitOfTheQuota() throws Exception {
        // La respuesta en streaming se completa con un segundo despacho (ASYNC): no debe contar otra vez.
        when(askService.askStream(anyString()))
                .thenReturn(reactor.core.publisher.Flux.just(new StreamEvent.Done(new AskResponse("ok", List.of()))));

        for (int i = 0; i < 2; i++) {
            var started = mockMvc.perform(post("/api/ask/stream").with(from("10.0.0.6"))
                            .contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"¿Y esto?\"}"))
                    .andReturn();
            mockMvc.perform(asyncDispatch(started)).andExpect(status().isOk());
        }

        ask("10.0.0.6").andExpect(status().isTooManyRequests());
    }
}
