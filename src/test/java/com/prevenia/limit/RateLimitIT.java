package com.prevenia.limit;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.prevenia.support.AbstractPostgresIT;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** El límite diario con la aplicación completa y su configuración real (cupo reducido a 2 para el test). */
@SpringBootTest(properties = "prevenia.rate-limit.requests-per-day=2")
class RateLimitIT extends AbstractPostgresIT {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void theThirdQuestionFromTheSameIpIsRejectedEvenForTheStreamingEndpoint() throws Exception {
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/ask")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"question\":\"   \"}")) // inválida: aun así consume cupo
                    .andExpect(status().isBadRequest());
        }

        mockMvc.perform(post("/api/ask/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"¿Y esto?\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
    }
}
