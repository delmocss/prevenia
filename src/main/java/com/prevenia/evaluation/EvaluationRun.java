package com.prevenia.evaluation;

import java.util.List;
import java.util.Map;

/** Resultado completo de evaluar una configuración de ingesta. Se guarda en {@code data/eval/resultados.json}. */
public record EvaluationRun(
        int chunkSize,
        int chunkOverlap,
        int chunks,
        String embeddingModel,
        String ranAt,
        int answerableQuestions,
        int unanswerableQuestions,
        Map<Integer, Double> recallAtK,
        double meanReciprocalRank,
        List<ThresholdPoint> thresholds,
        List<QuestionOutcome> questions) {

    /** Dos ejecuciones son de la misma configuración si usan el mismo tamaño y solapamiento. */
    boolean sameConfigurationAs(EvaluationRun other) {
        return chunkSize == other.chunkSize && chunkOverlap == other.chunkOverlap;
    }
}
