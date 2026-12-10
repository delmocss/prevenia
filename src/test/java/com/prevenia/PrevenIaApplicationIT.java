package com.prevenia;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.prevenia.support.AbstractPostgresIT;
import com.prevenia.support.ChatModelStubs;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

class PrevenIaApplicationIT extends AbstractPostgresIT {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void flywayEnablesThePgvectorExtension() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM pg_extension WHERE extname = 'vector'", Integer.class);

        assertThat(count).isEqualTo(1);
    }

    @Test
    void flywayCreatesTheVectorStoreWithAnHnswCosineIndex() {
        String indexDefinition = jdbcTemplate.queryForObject(
                "SELECT indexdef FROM pg_indexes WHERE indexname = 'vector_store_embedding_hnsw'", String.class);

        assertThat(indexDefinition).contains("hnsw").contains("vector_cosine_ops");
    }

    @Test
    void askEndpointWorksEndToEndWithAMockedModel() throws Exception {
        ChatModelStubs.answering(chatModel, "Respuesta simulada");

        mockMvc.perform(post("/api/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"¿Hola?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Respuesta simulada"));
    }
}
