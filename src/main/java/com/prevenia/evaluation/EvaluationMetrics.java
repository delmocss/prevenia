package com.prevenia.evaluation;

import java.util.List;

/** Métricas de recuperación. Todas devuelven fracciones entre 0 y 1. */
final class EvaluationMetrics {

    private EvaluationMetrics() {
    }

    /** Recall@k: de las preguntas con respuesta, en cuántas hay un fragmento correcto entre los k primeros. */
    static double recallAt(List<QuestionResult> results, int k) {
        List<QuestionResult> answerable = answerable(results);
        if (answerable.isEmpty()) {
            return 0.0;
        }
        long found = answerable.stream()
                .filter(r -> r.firstCorrectRank() != 0 && r.firstCorrectRank() <= k)
                .count();
        return (double) found / answerable.size();
    }

    /** Media de 1/posición del primer acierto (0 si no hay acierto): premia que el correcto salga arriba. */
    static double meanReciprocalRank(List<QuestionResult> results) {
        List<QuestionResult> answerable = answerable(results);
        if (answerable.isEmpty()) {
            return 0.0;
        }
        return answerable.stream()
                .mapToDouble(r -> r.firstCorrectRank() == 0 ? 0.0 : 1.0 / r.firstCorrectRank())
                .sum() / answerable.size();
    }

    /**
     * Simula el umbral: solo cuentan los k primeros fragmentos con similitud >= umbral,
     * que es lo que recibiría el modelo en producción.
     */
    static List<ThresholdPoint> thresholdSweep(List<QuestionResult> results, int k, List<Double> thresholds) {
        List<QuestionResult> answerable = answerable(results);
        List<QuestionResult> unanswerable = results.stream().filter(r -> !r.question().answerable()).toList();
        return thresholds.stream().map(t -> {
            long correct = answerable.stream().filter(r -> hasCorrectAbove(r, k, t)).count();
            long rejected = answerable.stream().filter(r -> passing(r, k, t).isEmpty()).count();
            long rightlyRejected = unanswerable.stream().filter(r -> passing(r, k, t).isEmpty()).count();
            return new ThresholdPoint(
                    t, ratio(correct, answerable.size()), ratio(rejected, answerable.size()),
                    ratio(rightlyRejected, unanswerable.size()));
        }).toList();
    }

    private static boolean hasCorrectAbove(QuestionResult result, int k, double threshold) {
        return passing(result, k, threshold).stream().anyMatch(result.question()::isCorrect);
    }

    private static List<RankedHit> passing(QuestionResult result, int k, double threshold) {
        return result.hits().stream().limit(k).filter(h -> h.score() >= threshold).toList();
    }

    private static List<QuestionResult> answerable(List<QuestionResult> results) {
        return results.stream().filter(r -> r.question().answerable()).toList();
    }

    private static double ratio(long part, int total) {
        return total == 0 ? 0.0 : (double) part / total;
    }
}
