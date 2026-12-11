package com.prevenia.evaluation;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Lectura de las preguntas y lectura/escritura de los resultados guardados. */
final class EvaluationFiles {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private EvaluationFiles() {
    }

    static List<EvalQuestion> loadQuestions(Path file) {
        List<EvalQuestion> questions = MAPPER.readValue(file.toFile(), new TypeReference<List<EvalQuestion>>() { });
        Set<Integer> ids = new HashSet<>();
        for (EvalQuestion question : questions) {
            if (!ids.add(question.id())) {
                throw new IllegalArgumentException("Id de pregunta repetido: " + question.id());
            }
        }
        return questions;
    }

    static List<EvaluationRun> loadRuns(Path file) {
        if (!Files.exists(file)) {
            return new ArrayList<>();
        }
        return new ArrayList<>(MAPPER.readValue(file.toFile(), new TypeReference<List<EvaluationRun>>() { }));
    }

    /** Guarda la ejecución; si ya había una con la misma configuración, la sustituye. */
    static List<EvaluationRun> saveRun(Path file, EvaluationRun run) {
        List<EvaluationRun> runs = loadRuns(file);
        runs.removeIf(run::sameConfigurationAs);
        runs.add(run);
        runs.sort(Comparator.comparingInt(EvaluationRun::chunkSize).thenComparingInt(EvaluationRun::chunkOverlap));
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        MAPPER.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), runs);
        return runs;
    }
}
