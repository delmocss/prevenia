package com.prevenia.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Sustituye al modelo de embeddings de Ollama en los tests de integración. */
@TestConfiguration(proxyBeanMethods = false)
public class FakeEmbeddingConfig {

    @Bean
    @Primary
    FakeEmbeddingModel fakeEmbeddingModel() {
        return new FakeEmbeddingModel();
    }
}
