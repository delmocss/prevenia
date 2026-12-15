package com.prevenia.evaluation;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** Genera {@code docs/evaluacion.md} a partir de los resultados guardados. */
final class ReportWriter {

    private ReportWriter() {
    }

    static String render(List<EvaluationRun> runs, int thresholdK) {
        StringBuilder md = new StringBuilder();
        md.append("# Evaluación de la recuperación\n\n");
        md.append("> Generado automáticamente por el runner de evaluación (perfil `eval`). No editar a mano: ")
                .append("se regenera con cada ejecución.\n\n");
        if (runs.isEmpty()) {
            return md.append("Todavía no hay ejecuciones guardadas.\n").toString();
        }
        EvaluationRun first = runs.get(0);
        md.append("## Qué se mide\n\n");
        md.append("- **Conjunto:** ").append(first.answerableQuestions() + first.unanswerableQuestions())
                .append(" preguntas (`data/eval/preguntas.json`): ").append(first.answerableQuestions())
                .append(" con respuesta en las guías y ").append(first.unanswerableQuestions())
                .append(" sin respuesta.\n");
        md.append("- **Acierto:** un fragmento es correcto si es del documento y la página esperados ")
                .append("(la misma página que PrevenIA cita al usuario).\n");
        md.append("- **recall@k:** porcentaje de preguntas con respuesta en las que hay un fragmento correcto ")
                .append("entre los k más parecidos.\n");
        md.append("- **MRR:** media de 1/posición del primer acierto; más alto = el correcto sale más arriba.\n");
        md.append("- **Solo se evalúa la recuperación**, no el texto que genera el modelo. No se llama a ningún modelo ")
                .append("de chat: solo al de embeddings (`").append(first.embeddingModel()).append("`).\n");
        md.append("- **Limitación:** las preguntas las redactó el mismo asistente que construyó el sistema ")
                .append("(ver D-022 y D-032), así que el recall tiende a ser optimista. Las preguntas 31 a 46 se escribieron ")
                .append("después, con la página correcta buscada en el texto de los PDF y no con el propio sistema.\n\n");

        md.append("## Comparativa de configuraciones de fragmentado\n\n");
        md.append("| Tamaño | Solape | Fragmentos | recall@1 | recall@3 | recall@5 | recall@10 | MRR |\n");
        md.append("|---:|---:|---:|---:|---:|---:|---:|---:|\n");
        for (EvaluationRun run : runs) {
            md.append(String.format(Locale.ROOT, "| %d | %d | %d | %s | %s | %s | %s | %.3f |%n",
                    run.chunkSize(), run.chunkOverlap(), run.chunks(),
                    pct(run.recallAtK().get(1)), pct(run.recallAtK().get(3)), pct(run.recallAtK().get(5)),
                    pct(run.recallAtK().get(10)), run.meanReciprocalRank()));
        }

        EvaluationRun best = best(runs);
        md.append(String.format(Locale.ROOT,
                "%nMejor configuración medida: tamaño **%d**, solape **%d** (recall@5 y MRR más altos).%n%n",
                best.chunkSize(), best.chunkOverlap()));

        md.append("## Umbral de similitud (k = ").append(thresholdK).append(", configuración ")
                .append(best.chunkSize()).append("/").append(best.chunkOverlap()).append(")\n\n");
        md.append("Simula el umbral sobre los ").append(thresholdK).append(" fragmentos más parecidos, ")
                .append("que es lo que recibiría el modelo.\n\n");
        md.append("| Umbral | Con respuesta y página correcta | Con respuesta pero rechazadas | Sin respuesta rechazadas |\n");
        md.append("|---:|---:|---:|---:|\n");
        for (ThresholdPoint point : best.thresholds()) {
            md.append(String.format(Locale.ROOT, "| %.2f | %s | %s | %s |%n", point.threshold(),
                    pct(point.answerableCorrect()), pct(point.answerableRejected()),
                    pct(point.unanswerableRejected())));
        }

        md.append("\n## Preguntas con respuesta que no se recuperan en el top-").append(best.recallAtK().size() == 0
                ? 10 : maxK(best)).append(" (").append(best.chunkSize()).append("/").append(best.chunkOverlap())
                .append(")\n\n");
        List<QuestionOutcome> misses = best.questions().stream()
                .filter(q -> q.answerable() && q.firstCorrectRank() == 0).toList();
        if (misses.isEmpty()) {
            md.append("Ninguna: todas las preguntas con respuesta tienen su página entre los fragmentos recuperados.\n");
        } else {
            for (QuestionOutcome q : misses) {
                md.append("- **").append(q.id()).append(".** ").append(q.question()).append(" — esperado: ")
                        .append(sources(q)).append(String.format(Locale.ROOT, "; mejor similitud %.2f%n", q.bestScore()));
            }
        }

        md.append("\n## Preguntas con respuesta que salen por debajo del top-1 (")
                .append(best.chunkSize()).append("/").append(best.chunkOverlap()).append(")\n\n");
        List<QuestionOutcome> late = best.questions().stream()
                .filter(q -> q.answerable() && q.firstCorrectRank() > 1).toList();
        if (late.isEmpty()) {
            md.append("Ninguna.\n");
        } else {
            for (QuestionOutcome q : late) {
                md.append("- **").append(q.id()).append(".** ").append(q.question())
                        .append(String.format(Locale.ROOT, " — primer acierto en la posición %d (similitud %.2f)%n",
                                q.firstCorrectRank(), q.firstCorrectScore()));
            }
        }

        md.append("\n## Preguntas sin respuesta: mejor similitud obtenida (").append(best.chunkSize()).append("/")
                .append(best.chunkOverlap()).append(")\n\n");
        for (QuestionOutcome q : best.questions()) {
            if (!q.answerable()) {
                md.append(String.format(Locale.ROOT, "- %s — **%.2f**%n", q.question(), q.bestScore()));
            }
        }
        double lowestCorrect = best.questions().stream()
                .filter(q -> q.answerable() && q.firstCorrectRank() > 0)
                .mapToDouble(QuestionOutcome::firstCorrectScore).min().orElse(0.0);
        md.append(String.format(Locale.ROOT,
                "%nPara comparar: la similitud más baja con la que aún apareció un fragmento correcto es **%.2f**.%n",
                lowestCorrect));
        return md.toString();
    }

    static EvaluationRun best(List<EvaluationRun> runs) {
        return runs.stream()
                .max(Comparator.<EvaluationRun>comparingDouble(r -> r.recallAtK().getOrDefault(5, 0.0))
                        .thenComparingDouble(EvaluationRun::meanReciprocalRank))
                .orElseThrow();
    }

    private static int maxK(EvaluationRun run) {
        return run.recallAtK().keySet().stream().mapToInt(Integer::intValue).max().orElse(10);
    }

    private static String sources(QuestionOutcome q) {
        return q.expected().stream()
                .map(s -> s.document().replace(".pdf", "") + " p. " + s.page())
                .collect(Collectors.joining(" o "));
    }

    private static String pct(Double fraction) {
        return String.format(Locale.ROOT, "%.0f %%", (fraction == null ? 0.0 : fraction) * 100);
    }
}
