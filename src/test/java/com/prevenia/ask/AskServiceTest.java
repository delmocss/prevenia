package com.prevenia.ask;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.prevenia.support.ChatModelStubs;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

@ExtendWith(MockitoExtension.class)
class AskServiceTest {

    private static final String QUESTION = "¿Cómo debe circular una carretilla con carga?";

    @Mock
    private VectorStore vectorStore;

    @Mock
    private ChatModel chatModel;

    private final io.micrometer.core.instrument.simple.SimpleMeterRegistry meters =
            new io.micrometer.core.instrument.simple.SimpleMeterRegistry();

    private AskService service() {
        return new AskService(vectorStore, chatModel, new RagProperties(5, 0.5), meters);
    }

    private static Document fragmentDocument(String id, String text, String file, int page, String section) {
        Map<String, Object> metadata = section == null
                ? Map.of("document", file, "title", "Título de " + file, "page", page)
                : Map.of("document", file, "title", "Título de " + file, "page", page, "section", section);
        return Document.builder().id(id).text(text).metadata(metadata).score(0.8).build();
    }

    // ---- Camino 1: nada supera el umbral ----

    @Test
    void whenNothingPassesTheThresholdItAnswersWithTheFixedMessageAndNeverCallsTheModel() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

        AskResponse response = service().ask("¿Cuál es la capital de Francia?");

        assertThat(response.answer()).isEqualTo("No lo encuentro en las guías cargadas");
        assertThat(response.citations()).isEmpty();
        verifyNoInteractions(chatModel);
    }

    @Test
    void theSearchUsesTheConfiguredTopKThresholdAndTheQuestion() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

        new AskService(vectorStore, chatModel, new RagProperties(3, 0.62), meters).ask(QUESTION);

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(captor.capture());
        assertThat(captor.getValue().getQuery()).isEqualTo(QUESTION);
        assertThat(captor.getValue().getTopK()).isEqualTo(3);
        assertThat(captor.getValue().getSimilarityThreshold()).isEqualTo(0.62);
    }

    @Test
    void fragmentsWithoutCitableMetadataAreIgnoredSoTheModelIsNotCalled() {
        Document noPage = Document.builder().id("1").text("texto").metadata(Map.of("document", "a.pdf")).score(0.9).build();
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(noPage));

        AskResponse response = service().ask(QUESTION);

        assertThat(response.answer()).isEqualTo(AskService.NOT_FOUND_MESSAGE);
        verifyNoInteractions(chatModel);
    }

    // ---- Camino 2: hay fragmentos y el modelo responde ----

    @Test
    void withFragmentsItCallsTheModelOnceAndBuildsCitationsFromTheMetadata() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(
                fragmentDocument("a", "Circular con la carga baja.", "ntp-715.pdf", 5, "Utilización"),
                fragmentDocument("b", "Estanterías con placa de carga.", "ntp-852.pdf", 3, null)));
        ChatModelStubs.answering(chatModel, "Circula con la carga baja [F1]. Revisa la placa de carga [F2].");

        AskResponse response = service().ask(QUESTION);

        assertThat(response.answer())
                .isEqualTo("Circula con la carga baja [ntp-715, p. 5]. Revisa la placa de carga [ntp-852, p. 3].");
        assertThat(response.citations()).containsExactly(
                new Citation("ntp-715.pdf", "Título de ntp-715.pdf", 5, "Utilización"),
                new Citation("ntp-852.pdf", "Título de ntp-852.pdf", 3, null));
        verify(chatModel).call(any(Prompt.class));
    }

    @Test
    void thePromptCarriesTheRulesTheNumberedFragmentsAndTheQuestion() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(
                fragmentDocument("a", "Circular con la carga baja.", "ntp-715.pdf", 5, null)));
        ChatModelStubs.answering(chatModel, "Respuesta [F1].");

        service().ask(QUESTION);

        ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(captor.capture());
        String prompt = captor.getValue().getContents();
        assertThat(prompt)
                .contains("SOLO")
                .contains("<fragmento id=\"F1\">")
                .contains("Circular con la carga baja.")
                .contains(QUESTION);
    }

    @Test
    void anInventedMarkerNeverBecomesACitationAndFallsBackToTheConsultedFragments() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(
                fragmentDocument("a", "Texto.", "ntp-715.pdf", 5, null)));
        ChatModelStubs.answering(chatModel, "Respuesta con fuente falsa [F8].");

        AskResponse response = service().ask(QUESTION);

        assertThat(response.answer()).isEqualTo("Respuesta con fuente falsa.");
        assertThat(response.citations()).extracting(Citation::document).containsExactly("ntp-715.pdf");
    }

    @Test
    void thinkingBlocksAreStrippedFromTheModelOutput() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(
                fragmentDocument("a", "Texto.", "ntp-715.pdf", 5, null)));
        ChatModelStubs.answering(chatModel, "<think>razonamiento interno\nen varias líneas</think>Respuesta [F1].");

        AskResponse response = service().ask(QUESTION);

        assertThat(response.answer()).isEqualTo("Respuesta [ntp-715, p. 5].");
    }

    // ---- Camino 3: hay fragmentos pero el modelo dice que no está ----

    @Test
    void whenTheModelSaysTheAnswerIsNotInTheFragmentsThereAreNoCitations() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(
                fragmentDocument("a", "Texto poco relacionado.", "ntp-715.pdf", 5, null)));
        ChatModelStubs.answering(chatModel, "No lo encuentro en las guías cargadas.");

        AskResponse response = service().ask(QUESTION);

        assertThat(response.answer()).isEqualTo(AskService.NOT_FOUND_MESSAGE);
        assertThat(response.citations()).isEmpty();
        verify(chatModel).call(any(Prompt.class));
    }

    @Test
    void theNotFoundPhraseIsRecognisedIgnoringCaseAccentsAndExtraText() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(
                fragmentDocument("a", "Texto.", "ntp-715.pdf", 5, null)));
        ChatModelStubs.answering(chatModel, "Lo siento. NO LO ENCUENTRO EN LAS GUIAS CARGADAS, pero quizá sea 42 [F1].");

        AskResponse response = service().ask(QUESTION);

        assertThat(response.answer()).isEqualTo(AskService.NOT_FOUND_MESSAGE);
        assertThat(response.citations()).isEmpty();
    }

    @Test
    void aBlankModelAnswerIsTreatedAsNotFound() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(
                fragmentDocument("a", "Texto.", "ntp-715.pdf", 5, null)));
        ChatModelStubs.answering(chatModel, "   ");

        AskResponse response = service().ask(QUESTION);

        assertThat(response.answer()).isEqualTo(AskService.NOT_FOUND_MESSAGE);
        assertThat(response.citations()).isEmpty();
    }

    @Test
    void theModelIsNotCalledWhenThereAreNoFragmentsEvenIfItWouldHaveAnswered() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

        service().ask(QUESTION);

        verify(chatModel, never()).call(any(Prompt.class));
    }
}
