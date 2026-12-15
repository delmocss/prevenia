package com.prevenia.ask;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.prevenia.support.ChatModelStubs;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import reactor.core.publisher.Flux;

@ExtendWith(MockitoExtension.class)
class AskServiceStreamingTest {

    private static final String QUESTION = "¿Cómo debe circular una carretilla con carga?";

    @Mock
    private VectorStore vectorStore;

    @Mock
    private ChatModel chatModel;

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();

    private AskService service() {
        return new AskService(vectorStore, chatModel, new RagProperties(5, 0.5), meters);
    }

    private static Document fragment(String id, String file, int page) {
        return Document.builder().id(id).text("Texto de " + file).score(0.8)
                .metadata(Map.of("document", file, "title", "Título", "page", page)).build();
    }

    private static String textOf(List<StreamEvent> events) {
        StringBuilder text = new StringBuilder();
        events.stream().filter(StreamEvent.Token.class::isInstance)
                .forEach(e -> text.append(((StreamEvent.Token) e).text()));
        return text.toString();
    }

    private static AskResponse doneOf(List<StreamEvent> events) {
        StreamEvent last = events.get(events.size() - 1);
        assertThat(last).isInstanceOf(StreamEvent.Done.class);
        return ((StreamEvent.Done) last).response();
    }

    @Test
    void whenNothingPassesTheThresholdItEmitsOnlyTheFixedAnswerAndNeverCallsTheModel() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

        List<StreamEvent> events = service().askStream("¿Capital de Francia?").collectList().block();

        assertThat(events).hasSize(1);
        assertThat(doneOf(events).answer()).isEqualTo(AskService.NOT_FOUND_MESSAGE);
        assertThat(doneOf(events).citations()).isEmpty();
        verifyNoInteractions(chatModel);
    }

    @Test
    void aFailingSearchBecomesAnErrorSignalInsteadOfBeingThrownAndRecordsTheErrorMetric() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenThrow(new IllegalStateException("db caída"));

        Flux<StreamEvent> flux = service().askStream(QUESTION);

        assertThatThrownBy(() -> flux.collectList().block()).hasMessageContaining("db caída");
        assertThat(meters.get("prevenia.ask.duration").tag("mode", "stream").tag("outcome", "error").timer().count())
                .isEqualTo(1);
    }

    @Test
    void itStreamsCleanTextAndEndsWithTheDefinitiveAnswerAndCitations() {
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(fragment("a", "ntp-715.pdf", 5)));
        ChatModelStubs.streaming(chatModel, "<think>hmm</think>", "Circula con la carga ", "baja [F", "1].");

        List<StreamEvent> events = service().askStream(QUESTION).collectList().block();

        assertThat(textOf(events)).isEqualTo("Circula con la carga baja [ntp-715, p. 5].");
        AskResponse done = doneOf(events);
        assertThat(done.answer()).isEqualTo("Circula con la carga baja [ntp-715, p. 5].");
        assertThat(done.citations()).containsExactly(new Citation("ntp-715.pdf", "Título", 5, null));
    }

    @Test
    void theStreamedAnswerAndThePlainAnswerAreTheSame() {
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(fragment("a", "ntp-715.pdf", 5), fragment("b", "ntp-852.pdf", 3)));
        ChatModelStubs.streaming(chatModel, "Primero [F1]. ", "Segundo [F2].");
        ChatModelStubs.answering(chatModel, "Primero [F1]. Segundo [F2].");

        AskResponse streamed = doneOf(service().askStream(QUESTION).collectList().block());
        AskResponse plain = service().ask(QUESTION);

        assertThat(streamed).isEqualTo(plain);
    }

    @Test
    void ifTheModelSaysItCannotFindItTheDefinitiveAnswerIsTheFixedOneWithNoCitations() {
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(fragment("a", "ntp-715.pdf", 5)));
        ChatModelStubs.streaming(chatModel, "No lo encuentro ", "en las guías cargadas, pero [F1] habla de otra cosa.");

        AskResponse done = doneOf(service().askStream(QUESTION).collectList().block());

        assertThat(done.answer()).isEqualTo(AskService.NOT_FOUND_MESSAGE);
        assertThat(done.citations()).isEmpty();
    }

    @Test
    void aModelFailureReachesTheSubscriberAndIsCountedAsAnError() {
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(fragment("a", "ntp-715.pdf", 5)));
        ChatModelStubs.streamingThenFailing(chatModel, "Empiezo ", new IllegalStateException("Ollama caído"));

        Flux<StreamEvent> flux = service().askStream(QUESTION);

        assertThatThrownBy(() -> flux.collectList().block()).hasMessageContaining("Ollama caído");
        assertThat(meters.get("prevenia.ask.duration").tag("mode", "stream").tag("outcome", "error")
                .timer().count()).isEqualTo(1);
    }

    // ---- Métricas ----

    @Test
    void metricsCountAnsweredAndNotFoundQuestionsSeparately() {
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(fragment("a", "ntp-715.pdf", 5)))
                .thenReturn(List.of());
        ChatModelStubs.streaming(chatModel, "Respuesta [F1].");
        AskService service = service();

        service.askStream(QUESTION).collectList().block();
        service.askStream("¿Capital de Francia?").collectList().block();

        assertThat(meters.get("prevenia.ask.duration").tag("mode", "stream").tag("outcome", "answered")
                .timer().count()).isEqualTo(1);
        assertThat(meters.get("prevenia.ask.duration").tag("mode", "stream").tag("outcome", "not_found")
                .timer().count()).isEqualTo(1);
    }

    @Test
    void metricsRecordTimeToFirstTokenAndTheBestSimilarity() {
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(fragment("a", "ntp-715.pdf", 5)));
        ChatModelStubs.streaming(chatModel, "Hola ", "mundo [F1].");

        service().askStream(QUESTION).collectList().block();

        assertThat(meters.get("prevenia.ask.first_token").timer().count()).isEqualTo(1);
        assertThat(meters.get("prevenia.retrieval.best_score").summary().max()).isEqualTo(0.8);
    }

    @Test
    void thePlainEndpointAlsoRecordsItsDuration() {
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(fragment("a", "ntp-715.pdf", 5)));
        ChatModelStubs.answering(chatModel, "Respuesta [F1].");

        service().ask(QUESTION);

        assertThat(meters.get("prevenia.ask.duration").tag("mode", "sync").tag("outcome", "answered")
                .timer().count()).isEqualTo(1);
    }

    @Test
    void totalDurationIncludesRetrievalSoItIsNeverShorterThanTheTimeToFirstToken() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenAnswer(invocation -> {
            Thread.sleep(60); // la búsqueda tarda: debe contar en las dos medidas
            return List.of(fragment("a", "ntp-715.pdf", 5));
        });
        ChatModelStubs.streaming(chatModel, "Respuesta [F1].");

        service().askStream(QUESTION).collectList().block();

        double firstToken = meters.get("prevenia.ask.first_token").timer().totalTime(java.util.concurrent.TimeUnit.MILLISECONDS);
        double total = meters.get("prevenia.ask.duration").timer().totalTime(java.util.concurrent.TimeUnit.MILLISECONDS);
        assertThat(firstToken).isGreaterThanOrEqualTo(60);
        assertThat(total).isGreaterThanOrEqualTo(firstToken);
    }
}
