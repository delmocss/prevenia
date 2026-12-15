package com.prevenia.evaluation;

import java.util.List;

/**
 * Una pregunta del conjunto de evaluación ({@code data/eval/preguntas.json}).
 * <p>
 * Las respuestas correctas son una lista porque a veces la misma información está en varias páginas.
 * Las preguntas "unanswerable" no tienen ninguna: miden que el umbral rechaza lo que las guías no contestan.
 */
public record EvalQuestion(int id, String question, String type, List<ExpectedSource> expected) {

    public static final String ANSWERABLE = "answerable";
    public static final String UNANSWERABLE = "unanswerable";

    public EvalQuestion {
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("La pregunta " + id + " está vacía");
        }
        if (!ANSWERABLE.equals(type) && !UNANSWERABLE.equals(type)) {
            throw new IllegalArgumentException("Pregunta " + id + ": tipo desconocido '" + type + "'");
        }
        expected = expected == null ? List.of() : List.copyOf(expected);
        if (ANSWERABLE.equals(type) && expected.isEmpty()) {
            throw new IllegalArgumentException("Pregunta " + id + ": una pregunta con respuesta necesita 'expected'");
        }
        if (UNANSWERABLE.equals(type) && !expected.isEmpty()) {
            throw new IllegalArgumentException("Pregunta " + id + ": una pregunta sin respuesta no lleva 'expected'");
        }
        for (ExpectedSource source : expected) {
            if (source.document() == null || source.document().isBlank() || source.page() < 1) {
                throw new IllegalArgumentException("Pregunta " + id + ": 'expected' incompleto");
            }
        }
    }

    public boolean answerable() {
        return ANSWERABLE.equals(type);
    }

    /** Un fragmento es correcto si es del documento y la página esperados. */
    boolean isCorrect(RankedHit hit) {
        return expected.stream()
                .anyMatch(source -> source.document().equals(hit.document()) && source.page() == hit.page());
    }
}
