package com.prevenia;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.mistralai.MistralAiChatModel;
import org.springframework.ai.mistralai.MistralAiEmbeddingModel;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Comprueba que cambiar de proveedor es solo configuración: con el perfil "cloud" la aplicación arranca con
 * Mistral y sin Ollama. La clave es falsa y no se hace ninguna llamada de red: el CI nunca usa un modelo real.
 */
@SpringBootTest(properties = {"spring.ai.mistralai.api-key=clave-falsa-de-test"})
@ActiveProfiles("cloud")
class CloudProfileIT {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:0.8.7-pg17").asCompatibleSubstituteFor("postgres"));

    static {
        POSTGRES.start();
    }

    @Autowired
    ChatModel chatModel;

    @Autowired
    EmbeddingModel embeddingModel;

    @Autowired
    ApplicationContext context;

    @Test
    void cloudProfileUsesMistralForChatAndEmbeddings() {
        assertThat(chatModel).isInstanceOf(MistralAiChatModel.class);
        assertThat(embeddingModel).isInstanceOf(MistralAiEmbeddingModel.class);
    }

    @Test
    void cloudProfileDoesNotCreateOllamaBeans() {
        assertThat(context.getBeansOfType(OllamaChatModel.class)).isEmpty();
    }
}
