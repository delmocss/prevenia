package com.prevenia.support;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

/**
 * Modelo de embeddings falso para los tests: el mismo texto da siempre el mismo vector de 1024
 * dimensiones y no hay ninguna llamada de red. Se puede configurar para fallar.
 */
public class FakeEmbeddingModel implements EmbeddingModel {

    public static final int DIMENSIONS = 1024;

    private final AtomicBoolean failing = new AtomicBoolean(false);

    public void failing(boolean failing) {
        this.failing.set(failing);
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        failIfRequested();
        List<Embedding> embeddings = new ArrayList<>();
        List<String> texts = request.getInstructions();
        for (int i = 0; i < texts.size(); i++) {
            embeddings.add(new Embedding(vectorFor(texts.get(i)), i));
        }
        return new EmbeddingResponse(embeddings);
    }

    @Override
    public float[] embed(Document document) {
        failIfRequested();
        return vectorFor(document.getText());
    }

    @Override
    public int dimensions() {
        return DIMENSIONS;
    }

    private void failIfRequested() {
        if (failing.get()) {
            throw new IllegalStateException("Ollama no responde (simulado)");
        }
    }

    private static float[] vectorFor(String text) {
        Random random = new Random(text.hashCode());
        float[] vector = new float[DIMENSIONS];
        double norm = 0;
        for (int i = 0; i < DIMENSIONS; i++) {
            vector[i] = (float) random.nextGaussian();
            norm += vector[i] * vector[i];
        }
        norm = Math.sqrt(norm);
        for (int i = 0; i < DIMENSIONS; i++) {
            vector[i] /= (float) norm;
        }
        return vector;
    }
}
