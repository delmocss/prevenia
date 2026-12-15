package com.prevenia.evaluation;

import java.util.Comparator;
import java.util.List;

/** Lo que recuperó el sistema para una pregunta, ordenado de más a menos parecido. */
record QuestionResult(EvalQuestion question, List<RankedHit> hits) {

    QuestionResult {
        hits = hits.stream().sorted(Comparator.comparingDouble(RankedHit::score).reversed()).toList();
    }

    /** Posición (desde 1) del primer fragmento correcto, o 0 si ninguno lo es. */
    int firstCorrectRank() {
        for (int i = 0; i < hits.size(); i++) {
            if (question.isCorrect(hits.get(i))) {
                return i + 1;
            }
        }
        return 0;
    }

    /** Similitud del fragmento más parecido (0 si no se recuperó nada). */
    double bestScore() {
        return hits.isEmpty() ? 0.0 : hits.get(0).score();
    }

    /** Similitud del primer fragmento correcto, o 0 si no apareció. */
    double firstCorrectScore() {
        int rank = firstCorrectRank();
        return rank == 0 ? 0.0 : hits.get(rank - 1).score();
    }
}
