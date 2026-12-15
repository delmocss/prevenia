package com.prevenia.evaluation;

import java.util.List;

/** Resultado guardado de una pregunta en una ejecución. {@code firstCorrectRank} es 0 si no apareció. */
public record QuestionOutcome(
        int id, String question, boolean answerable, List<ExpectedSource> expected,
        int firstCorrectRank, double firstCorrectScore, double bestScore) {
}
