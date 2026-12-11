package com.prevenia.ask;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

/**
 * Responde preguntas usando SOLO fragmentos de las guías (RAG: recuperar y luego generar).
 * <ol>
 *   <li>Recupera los k fragmentos más parecidos que superen el umbral de similitud.</li>
 *   <li>Si no hay ninguno, devuelve la respuesta fija SIN llamar al modelo.</li>
 *   <li>Si los hay, el modelo responde con ellos y las citas se construyen desde sus metadatos.</li>
 * </ol>
 */
@Service
public class AskService {

    static final String NOT_FOUND_MESSAGE = "No lo encuentro en las guías cargadas";

    private static final Logger log = LoggerFactory.getLogger(AskService.class);
    private static final Pattern THINKING_BLOCK = Pattern.compile("(?s)<think>.*?</think>");

    private final VectorStore vectorStore;
    private final RagProperties properties;
    // Se inyecta ChatModel (y no ChatClient.Builder) para poder simularlo con Mockito en los tests.
    private final ChatClient chatClient;

    public AskService(VectorStore vectorStore, ChatModel chatModel, RagProperties properties) {
        this.vectorStore = vectorStore;
        this.properties = properties;
        this.chatClient = ChatClient.builder(chatModel)
                .defaultSystem(RagPromptBuilder.SYSTEM_PROMPT)
                .build();
    }

    public AskResponse ask(String question) {
        List<Fragment> fragments = retrieve(question);
        if (fragments.isEmpty()) {
            log.info("Ningún fragmento supera el umbral {}: se responde sin llamar al modelo",
                    properties.similarityThreshold());
            return notFound();
        }
        log.info("{} fragmento(s) recuperado(s), mejor similitud {}", fragments.size(),
                String.format(Locale.ROOT, "%.3f", fragments.get(0).score()));

        String raw = chatClient.prompt()
                .user(RagPromptBuilder.userMessage(question, fragments))
                .call()
                .content();
        String answer = raw == null ? "" : THINKING_BLOCK.matcher(raw).replaceAll("").strip();

        if (answer.isEmpty() || declaresNotFound(answer)) {
            return notFound();
        }
        CitationRewriter.Result result = CitationRewriter.rewrite(answer, fragments);
        return new AskResponse(result.text(), result.citations());
    }

    private List<Fragment> retrieve(String question) {
        SearchRequest request = SearchRequest.builder()
                .query(question)
                .topK(properties.topK())
                .similarityThreshold(properties.similarityThreshold())
                .build();
        return vectorStore.similaritySearch(request).stream()
                .map(document -> {
                    var fragment = Fragment.from(document);
                    if (fragment.isEmpty()) {
                        log.warn("Fragmento {} sin metadatos de documento o página: se ignora", document.getId());
                    }
                    return fragment;
                })
                .flatMap(java.util.Optional::stream)
                .toList();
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
