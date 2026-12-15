package com.prevenia.support;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.List;
import reactor.core.publisher.Flux;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;

/**
 * Configura un {@link ChatModel} simulado con Mockito.
 * <p>
 * {@code ChatClient} pide al modelo sus opciones por defecto ({@code getOptions()}) y las copia con
 * {@code mutate()}; un mock sin configurar devuelve {@code null} y falla. Por eso se stubbea también.
 */
public final class ChatModelStubs {

    private ChatModelStubs() {
    }

    public static void answering(ChatModel chatModel, String answer) {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(answer)))));
    }

    /** El modelo responde en streaming, emitiendo cada texto como un trozo distinto. */
    public static void streaming(ChatModel chatModel, String... chunks) {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.fromArray(chunks)
                .map(chunk -> new ChatResponse(List.of(new Generation(new AssistantMessage(chunk))))));
    }

    /** El modelo falla a mitad del stream. */
    public static void streamingThenFailing(ChatModel chatModel, String firstChunk, RuntimeException error) {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux
                .just(new ChatResponse(List.of(new Generation(new AssistantMessage(firstChunk)))))
                .concatWith(Flux.error(error)));
    }
}
