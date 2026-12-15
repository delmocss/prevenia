package com.prevenia.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class EvalQuestionTest {

    @Test
    void anAnswerableQuestionNeedsAnExpectedPage() {
        assertThatThrownBy(() -> new EvalQuestion(1, "¿algo?", EvalQuestion.ANSWERABLE, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anUnanswerableQuestionMustNotHaveOne() {
        assertThatThrownBy(() -> new EvalQuestion(1, "¿algo?", EvalQuestion.UNANSWERABLE,
                List.of(new ExpectedSource("a.pdf", 1))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anUnknownTypeIsRejected() {
        assertThatThrownBy(() -> new EvalQuestion(1, "¿algo?", "otro", List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void pagesStartAtOne() {
        assertThatThrownBy(() -> new EvalQuestion(1, "¿algo?", EvalQuestion.ANSWERABLE,
                List.of(new ExpectedSource("a.pdf", 0))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** Valida el fichero real que se versiona: si alguien lo rompe a mano, falla aquí y no en la evaluación. */
    @Test
    void theCommittedQuestionFileIsValid() {
        List<EvalQuestion> questions = EvaluationFiles.loadQuestions(Path.of("data/eval/preguntas.json"));

        assertThat(questions).hasSize(30);
        assertThat(questions).filteredOn(EvalQuestion::answerable).hasSize(26);
        assertThat(questions).extracting(EvalQuestion::question).doesNotHaveDuplicates();
        assertThat(questions).filteredOn(EvalQuestion::answerable)
                .flatExtracting(EvalQuestion::expected)
                .extracting(ExpectedSource::document)
                .allMatch(name -> name.endsWith(".pdf"))
                .doesNotContainNull();
    }
}
