package com.prevenia.ask;

import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.text.Normalizer;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

/**
 * Responde preguntas usando SOLO fragmentos de las guías (RAG: recuperar y luego generar).
 * <ol>
 *   <li>Recupera los k fragmentos más parecidos que superen el umbral de similitud.</li>
 *   <li>Si no hay ninguno, devuelve la respuesta fija SIN llamar al modelo.</li>
 *   <li>Si los hay, el modelo responde con ellos y las citas se construyen desde sus metadatos.</li>
 * </ol>
 * Hay dos formas de obtener la respuesta, con el mismo resultado final: de golpe ({@link #ask}) o en streaming
 * ({@link #askStream}). Ambas registran métricas Micrometer de latencia y de resultado.
 */
@Service
public class AskService {

    static final String NOT_FOUND_MESSAGE = "No lo encuentro en las guías cargadas";

    private static final Logger log = LoggerFactory.getLogger(AskService.class);
    private static final Pattern THINKING_BLOCK = Pattern.compile("(?s)<think>.*?</think>");
    /** Si el modelo no emite nada en este tiempo, se corta el stream con un error. */
    private static final Duration STREAM_TIMEOUT = Duration.ofMinutes(2);

    static final String OUTCOME_ANSWERED = "answered";
    static final String OUTCOME_NOT_FOUND = "not_found";
    static final String OUTCOME_ERROR = "error";

    private final VectorStore vectorStore;
    private final RagProperties properties;
    private final MeterRegistry meters;
    private final DistributionSummary bestScore;
    // Se inyecta ChatModel (y no ChatClient.Builder) para poder simularlo con Mockito en los tests.
    private final ChatClient chatClient;

    public AskService(VectorStore vectorStore, ChatModel chatModel, RagProperties properties, MeterRegistry meters) {
        this.vectorStore = vectorStore;
        this.properties = properties;
        this.meters = meters;
        // Con qué similitud llega el mejor fragmento: sirve para vigilar en producción si el umbral sigue bien.
        this.bestScore = DistributionSummary.builder("prevenia.retrieval.best_score")
                .description("Similitud del mejor fragmento recuperado (solo cuando hay alguno)")
                .register(meters);
        this.chatClient = ChatClient.builder(chatModel)
                .defaultSystem(RagPromptBuilder.SYSTEM_PROMPT)
                .build();
    }

    public AskResponse ask(String question) {
        Timer.Sample sample = Timer.start(meters);
        String outcome = OUTCOME_ERROR;
        try {
            List<Fragment> fragments = retrieve(question);
            if (fragments.isEmpty()) {
                outcome = OUTCOME_NOT_FOUND;
                return notFound();
            }
            String raw = chatClient.prompt()
                    .user(RagPromptBuilder.userMessage(question, fragments))
                    .call()
                    .content();
            AskResponse response = finish(raw, fragments);
            outcome = outcomeOf(response);
            return response;
        } finally {
            sample.stop(durationTimer("sync", outcome));
        }
    }

    /**
     * Igual que {@link #ask}, pero emitiendo el texto según lo genera el modelo. Siempre termina con un
     * {@link StreamEvent.Done} que lleva la respuesta definitiva (la que se devolvería de golpe): si el modelo
     * escribió algo raro por el camino, el cliente lo sustituye por esa versión.
     */
    public Flux<StreamEvent> askStream(String question) {
        Timer.Sample sample = Timer.start(meters);
        List<Fragment> fragments;
        try {
            fragments = retrieve(question);
        } catch (RuntimeException e) {
            // Si falla la búsqueda (embeddings o base de datos caídos) se avisa por el stream, como cualquier otro
            // fallo, y la métrica de error se registra; si se lanzara aquí, el cliente recibiría un 500 sin evento.
            sample.stop(durationTimer("stream", OUTCOME_ERROR));
            return Flux.error(e);
        }
        if (fragments.isEmpty()) {
            sample.stop(durationTimer("stream", OUTCOME_NOT_FOUND));
            return Flux.just(new StreamEvent.Done(notFound()));
        }
        return Flux.defer(() -> {
            // Estado propio de cada suscripción: el filtro y el texto acumulado no se comparten.
            StreamingAnswerFilter filter = new StreamingAnswerFilter(fragments);
            StringBuilder raw = new StringBuilder();
            AtomicBoolean firstToken = new AtomicBoolean(true);

            Flux<StreamEvent> tokens = chatClient.prompt()
                    .user(RagPromptBuilder.userMessage(question, fragments))
                    .stream()
                    .content()
                    .timeout(STREAM_TIMEOUT)
                    .doOnNext(chunk -> {
                        raw.append(chunk);
                        if (firstToken.compareAndSet(true, false)) {
                            sample.stop(timeToFirstToken());
                        }
                    })
                    .map(filter::accept)
                    .filter(text -> !text.isEmpty())
                    .map(StreamEvent.Token::new);

            Flux<StreamEvent> ending = Flux.defer(() -> {
                String tail = filter.finish();
                AskResponse response = finish(raw.toString(), fragments);
                return tail.isEmpty()
                        ? Flux.just(new StreamEvent.Done(response))
                        : Flux.just(new StreamEvent.Token(tail), new StreamEvent.Done(response));
            });
            return tokens.concatWith(ending);
        }).transform(events -> instrument(events, sample));
    }

    /**
     * Mide la duración total del stream y su resultado (respondida, no encontrada o error). Usa el mismo
     * cronómetro que arrancó antes de recuperar, para que incluya la búsqueda y sea siempre mayor que el
     * tiempo hasta el primer trozo.
     */
    private Flux<StreamEvent> instrument(Flux<StreamEvent> events, Timer.Sample sample) {
        String[] outcome = {OUTCOME_ERROR};
        AtomicBoolean recorded = new AtomicBoolean(false);
        // Se registra ANTES de propagar la señal final (y no con doFinally, que va después): así la métrica
        // ya existe cuando el cliente termina de leer. El AtomicBoolean evita contarla dos veces.
        Runnable record = () -> {
            if (recorded.compareAndSet(false, true)) {
                sample.stop(durationTimer("stream", outcome[0]));
            }
        };
        return events
                .doOnNext(event -> {
                    if (event instanceof StreamEvent.Done done) {
                        outcome[0] = outcomeOf(done.response());
                    }
                })
                .doOnComplete(record)
                .doOnError(error -> record.run())
                .doOnCancel(record);
    }

    /** Limpia lo que devolvió el modelo y construye la respuesta con citas desde los metadatos. */
    private AskResponse finish(String raw, List<Fragment> fragments) {
        String answer = raw == null ? "" : THINKING_BLOCK.matcher(raw).replaceAll("").strip();
        if (answer.isEmpty() || declaresNotFound(answer)) {
            return notFound();
        }
        CitationRewriter.Result result = CitationRewriter.rewrite(answer, fragments);
        return new AskResponse(result.text(), result.citations());
    }

    private static String outcomeOf(AskResponse response) {
        return response.citations().isEmpty() ? OUTCOME_NOT_FOUND : OUTCOME_ANSWERED;
    }

    private Timer durationTimer(String mode, String outcome) {
        return Timer.builder("prevenia.ask.duration")
                .description("Duración total de una pregunta, de la recuperación a la respuesta completa")
                .tag("mode", mode)
                .tag("outcome", outcome)
                .publishPercentileHistogram()
                .register(meters);
    }

    private Timer timeToFirstToken() {
        return Timer.builder("prevenia.ask.first_token")
                .description("Tiempo hasta el primer trozo de texto del modelo (lo que el usuario espera mirando la pantalla)")
                .register(meters);
    }

    private List<Fragment> retrieve(String question) {
        SearchRequest request = SearchRequest.builder()
                .query(question)
                .topK(properties.topK())
                .similarityThreshold(properties.similarityThreshold())
                .build();
        List<Fragment> fragments = vectorStore.similaritySearch(request).stream()
                .map(document -> {
                    var fragment = Fragment.from(document);
                    if (fragment.isEmpty()) {
                        log.warn("Fragmento {} sin metadatos de documento o página: se ignora", document.getId());
                    }
                    return fragment;
                })
                .flatMap(java.util.Optional::stream)
                .toList();
        if (fragments.isEmpty()) {
            log.info("Ningún fragmento supera el umbral {}: se responde sin llamar al modelo",
                    properties.similarityThreshold());
        } else {
            double best = fragments.get(0).score();
            bestScore.record(best);
            log.info("{} fragmento(s) recuperado(s), mejor similitud {}", fragments.size(),
                    String.format(Locale.ROOT, "%.3f", best));
        }
        return fragments;
    }

    /** El modelo puede añadir texto alrededor de la frase de "no encontrado"; en ese caso se descarta todo. */
    private static boolean declaresNotFound(String answer) {
        return withoutAccents(answer).contains(withoutAccents(NOT_FOUND_MESSAGE));
    }

    private static String withoutAccents(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
    }

    private static AskResponse notFound() {
        return new AskResponse(NOT_FOUND_MESSAGE, List.of());
    }
}
