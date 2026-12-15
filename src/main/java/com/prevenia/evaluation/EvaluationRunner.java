package com.prevenia.evaluation;

import com.prevenia.ingestion.ChunkMetadata;
import com.prevenia.ingestion.IngestionProperties;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Evalúa la recuperación sobre lo que haya ahora mismo en la base de datos y termina.
 * Solo con el perfil "eval": {@code mvn spring-boot:run -Dspring-boot.run.profiles=local,eval}.
 * <p>
 * Pide los {@code maxK} fragmentos más parecidos de cada pregunta SIN umbral (para poder simular cualquiera
 * después), calcula las métricas, guarda la ejecución y regenera {@code docs/evaluacion.md}.
 * No llama al modelo de chat, solo al de embeddings. Nunca se ejecuta en CI.
 */
@Component
@Profile("eval")
public class EvaluationRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(EvaluationRunner.class);
    private static final List<Integer> RECALL_KS = List.of(1, 3, 5, 10);
    private static final List<Double> THRESHOLDS =
            List.of(0.30, 0.35, 0.40, 0.45, 0.50, 0.55, 0.60, 0.65, 0.70);

    private final VectorStore vectorStore;
    private final JdbcClient jdbc;
    private final IngestionProperties ingestion;
    private final EvaluationProperties properties;
    private final String embeddingModel;

    public EvaluationRunner(
            VectorStore vectorStore, JdbcClient jdbc, IngestionProperties ingestion, EvaluationProperties properties,
            @Value("${spring.ai.ollama.embedding.model:desconocido}") String embeddingModel) {
        this.vectorStore = vectorStore;
        this.jdbc = jdbc;
        this.ingestion = ingestion;
        this.properties = properties;
        this.embeddingModel = embeddingModel;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        List<EvalQuestion> questions = EvaluationFiles.loadQuestions(properties.questionsFile());
        int chunks = jdbc.sql("SELECT count(*) FROM vector_store").query(Integer.class).single();
        if (chunks == 0) {
            throw new IllegalStateException("No hay fragmentos ingeridos: ejecuta antes la ingesta (perfil ingest)");
        }
        log.info("Evaluando {} preguntas sobre {} fragmentos (tamaño {}, solape {})",
                questions.size(), chunks, ingestion.chunkSize(), ingestion.chunkOverlap());

        List<QuestionResult> results = new ArrayList<>();
        for (EvalQuestion question : questions) {
            results.add(new QuestionResult(question, retrieve(question)));
        }

        EvaluationRun run = toRun(results, chunks);
        List<EvaluationRun> runs = EvaluationFiles.saveRun(properties.resultsFile(), run);
        Files.writeString(properties.reportFile(), ReportWriter.render(runs, properties.thresholdK()));
        log.info("recall@1={} recall@3={} recall@5={} recall@10={} MRR={}",
                run.recallAtK().get(1), run.recallAtK().get(3), run.recallAtK().get(5), run.recallAtK().get(10),
                run.meanReciprocalRank());
        log.info("Informe actualizado: {}", properties.reportFile().toAbsolutePath());
    }

    private List<RankedHit> retrieve(EvalQuestion question) {
        List<Document> documents = vectorStore.similaritySearch(SearchRequest.builder()
                .query(question.question())
                .topK(properties.maxK())
                .similarityThreshold(0.0)
                .build());
        return documents.stream()
                .filter(d -> d.getMetadata().get(ChunkMetadata.DOCUMENT) instanceof String
                        && d.getMetadata().get(ChunkMetadata.PAGE) instanceof Number)
                .map(d -> new RankedHit(
                        (String) d.getMetadata().get(ChunkMetadata.DOCUMENT),
                        ((Number) d.getMetadata().get(ChunkMetadata.PAGE)).intValue(),
                        d.getScore() == null ? 0.0 : d.getScore()))
                .toList();
    }

    private EvaluationRun toRun(List<QuestionResult> results, int chunks) {
        Map<Integer, Double> recall = new LinkedHashMap<>();
        for (int k : RECALL_KS) {
            recall.put(k, EvaluationMetrics.recallAt(results, k));
        }
        int answerable = (int) results.stream().filter(r -> r.question().answerable()).count();
        List<QuestionOutcome> outcomes = results.stream()
                .map(r -> new QuestionOutcome(
                        r.question().id(), r.question().question(), r.question().answerable(),
                        r.question().expected(), r.firstCorrectRank(), r.firstCorrectScore(), r.bestScore()))
                .toList();
        return new EvaluationRun(
                ingestion.chunkSize(), ingestion.chunkOverlap(), chunks, embeddingModel,
                LocalDate.now().toString(), answerable, results.size() - answerable, recall,
                EvaluationMetrics.meanReciprocalRank(results),
                EvaluationMetrics.thresholdSweep(results, properties.thresholdK(), THRESHOLDS), outcomes);
    }
}
