package com.prevenia.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import org.junit.jupiter.api.Test;

class EvaluationMetricsTest {

    private static final String DOC = "a.pdf";

    private static EvalQuestion answerable(int id, int page) {
        return new EvalQuestion(id, "pregunta " + id, EvalQuestion.ANSWERABLE, List.of(new ExpectedSource(DOC, page)));
    }

    private static EvalQuestion unanswerable(int id) {
        return new EvalQuestion(id, "fuera de tema " + id, EvalQuestion.UNANSWERABLE, List.of());
    }

    private static RankedHit hit(String doc, int page, double score) {
        return new RankedHit(doc, page, score);
    }

    @Test
    void recallCountsAHitOnlyWithinTheFirstKFragments() {
        // La correcta (página 3) sale en tercera posición.
        QuestionResult third = new QuestionResult(answerable(1, 3),
                List.of(hit(DOC, 9, 0.9), hit(DOC, 8, 0.8), hit(DOC, 3, 0.7)));
        QuestionResult first = new QuestionResult(answerable(2, 5), List.of(hit(DOC, 5, 0.9)));
        List<QuestionResult> results = List.of(third, first);

        assertThat(EvaluationMetrics.recallAt(results, 1)).isEqualTo(0.5);
        assertThat(EvaluationMetrics.recallAt(results, 2)).isEqualTo(0.5);
        assertThat(EvaluationMetrics.recallAt(results, 3)).isEqualTo(1.0);
    }

    @Test
    void theSamePageInAnotherDocumentIsNotAHit() {
        QuestionResult wrongDocument = new QuestionResult(answerable(1, 3), List.of(hit("otro.pdf", 3, 0.9)));

        assertThat(wrongDocument.firstCorrectRank()).isZero();
        assertThat(EvaluationMetrics.recallAt(List.of(wrongDocument), 5)).isZero();
    }

    @Test
    void hitsAreRankedByScoreEvenIfTheyArriveUnordered() {
        QuestionResult result = new QuestionResult(answerable(1, 3),
                List.of(hit(DOC, 8, 0.4), hit(DOC, 3, 0.9)));

        assertThat(result.firstCorrectRank()).isEqualTo(1);
    }

    @Test
    void unanswerableQuestionsDoNotCountForRecall() {
        List<QuestionResult> results = List.of(
                new QuestionResult(answerable(1, 3), List.of(hit(DOC, 3, 0.9))),
                new QuestionResult(unanswerable(2), List.of(hit(DOC, 1, 0.9))));

        assertThat(EvaluationMetrics.recallAt(results, 5)).isEqualTo(1.0);
    }

    @Test
    void meanReciprocalRankRewardsTheCorrectOneBeingOnTop() {
        List<QuestionResult> results = List.of(
                new QuestionResult(answerable(1, 3), List.of(hit(DOC, 3, 0.9))),                       // 1
                new QuestionResult(answerable(2, 3), List.of(hit(DOC, 1, 0.9), hit(DOC, 3, 0.8))),     // 1/2
                new QuestionResult(answerable(3, 3), List.of(hit(DOC, 1, 0.9))));                      // 0

        assertThat(EvaluationMetrics.meanReciprocalRank(results)).isCloseTo(0.5, within(1e-9));
    }

    @Test
    void thresholdSweepSeparatesWrongRejectionsFromRightOnes() {
        List<QuestionResult> results = List.of(
                new QuestionResult(answerable(1, 3), List.of(hit(DOC, 3, 0.70))),   // correcta y alta
                new QuestionResult(answerable(2, 3), List.of(hit(DOC, 3, 0.40))),   // correcta pero baja
                new QuestionResult(unanswerable(3), List.of(hit(DOC, 1, 0.35))),    // fuera de tema, baja
                new QuestionResult(unanswerable(4), List.of(hit(DOC, 1, 0.60))));   // fuera de tema, alta

        List<ThresholdPoint> sweep = EvaluationMetrics.thresholdSweep(results, 5, List.of(0.30, 0.50, 0.80));

        // 0,30: nada se rechaza
        assertThat(sweep.get(0).answerableCorrect()).isEqualTo(1.0);
        assertThat(sweep.get(0).unanswerableRejected()).isZero();
        // 0,50: se pierde la pregunta 2 (rechazo indebido) y se rechaza la 3
        assertThat(sweep.get(1).answerableCorrect()).isEqualTo(0.5);
        assertThat(sweep.get(1).answerableRejected()).isEqualTo(0.5);
        assertThat(sweep.get(1).unanswerableRejected()).isEqualTo(0.5);
        // 0,80: se rechaza todo
        assertThat(sweep.get(2).answerableCorrect()).isZero();
        assertThat(sweep.get(2).unanswerableRejected()).isEqualTo(1.0);
    }

    @Test
    void thresholdSweepOnlyLooksAtTheFirstKFragments() {
        // La correcta está en 2.ª posición: con k=1 no cuenta, con k=2 sí.
        QuestionResult result = new QuestionResult(answerable(1, 3), List.of(hit(DOC, 9, 0.9), hit(DOC, 3, 0.8)));

        assertThat(EvaluationMetrics.thresholdSweep(List.of(result), 1, List.of(0.5)).get(0).answerableCorrect())
                .isZero();
        assertThat(EvaluationMetrics.thresholdSweep(List.of(result), 2, List.of(0.5)).get(0).answerableCorrect())
                .isEqualTo(1.0);
    }
}
