package com.prevenia.support;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Base de los tests de integración: aplicación completa contra un PostgreSQL real con pgvector.
 * <p>
 * Los modelos van simulados (chat con Mockito, embeddings con {@link FakeEmbeddingModel}): el CI no llama
 * nunca a un modelo real. Un único contenedor y un único contexto de Spring se reutilizan en todas las clases
 * hijas, porque tienen la misma configuración; así los tests de integración no arrancan todo varias veces.
 */
// Cupo enorme: los tests comparten IP (127.0.0.1) y no deben toparse con el límite diario sin querer.
@SpringBootTest(properties = "prevenia.rate-limit.requests-per-day=1000000")
@AutoConfigureMockMvc
@Import(FakeEmbeddingConfig.class)
public abstract class AbstractPostgresIT {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:0.8.7-pg17").asCompatibleSubstituteFor("postgres"));

    static {
        POSTGRES.start();
    }

    @MockitoBean
    protected ChatModel chatModel;
}
