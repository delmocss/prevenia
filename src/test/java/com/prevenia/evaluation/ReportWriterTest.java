package com.prevenia.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReportWriterTest {

    private static EvaluationRun run(int chunkSize, double recall5, double mrr) {
        Map<Integer, Double> recall = new LinkedHashMap<>();
        recall.put(1, recall5 - 0.2);
        recall.put(3, recall5);
        recall.put(5, recall5);
        recall.put(10, recall5);
        List<QuestionOutcome> outcomes = List.of(
                new QuestionOutcome(1, "¿Dónde?", true, List.of(new ExpectedSource("a.pdf", 3)), 0, 0.0, 0.42),
                new QuestionOutcome(2, "¿Capital de Francia?", false, List.of(), 0, 0.0, 0.31));
        return new EvaluationRun(chunkSize, chunkSize / 10, 100, "bge-m3", "2026-12-11", 1, 1, recall, mrr,
                List.of(new ThresholdPoint(0.5, 0.5, 0.5, 1.0)), outcomes);
    }

    @Test
    void theBestConfigurationIsTheOneWithHighestRecallAtFive() {
        List<EvaluationRun> runs = List.of(run(500, 0.7, 0.5), run(1000, 0.9, 0.4), run(1500, 0.8, 0.9));

        assertThat(ReportWriter.best(runs).chunkSize()).isEqualTo(1000);
    }

    @Test
    void mrrBreaksTiesBetweenEqualRecall() {
        List<EvaluationRun> runs = List.of(run(500, 0.9, 0.5), run(1000, 0.9, 0.7));

        assertThat(ReportWriter.best(runs).chunkSize()).isEqualTo(1000);
    }

    @Test
    void theReportListsMissesAndOffTopicScores() {
        String report = ReportWriter.render(List.of(run(1000, 0.9, 0.7)), 5);

        assertThat(report)
                .contains("| 1000 | 100 | 100 |")
                .contains("¿Dónde?").contains("a p. 3")
                .contains("¿Capital de Francia?").contains("0.31")
                .contains("D-022");
    }

    @Test
    void savingARunReplacesTheOneWithTheSameConfiguration(@TempDir Path dir) {
        Path file = dir.resolve("resultados.json");
        EvaluationFiles.saveRun(file, run(1000, 0.5, 0.3));
        EvaluationFiles.saveRun(file, run(500, 0.6, 0.3));
        List<EvaluationRun> runs = EvaluationFiles.saveRun(file, run(1000, 0.9, 0.8));

        assertThat(runs).extracting(EvaluationRun::chunkSize).containsExactly(500, 1000);
        assertThat(runs.get(1).recallAtK().get(5)).isEqualTo(0.9);
        assertThat(Files.exists(file)).isTrue();
        assertThat(EvaluationFiles.loadRuns(file)).hasSize(2);
    }
}
