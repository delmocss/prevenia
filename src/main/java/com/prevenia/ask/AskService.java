package com.prevenia.ask;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Service;

/**
 * Fase 1: pregunta directa al modelo, sin RAG. Las fases 2 y 3 añadirán la recuperación
 * de fragmentos y las citas.
 */
@Service
public class AskService {

    private static final String SYSTEM_PROMPT = """
            Eres un asistente que responde en español, de forma breve y clara.
            Responde siempre y únicamente en español: no uses ningún otro idioma ni alfabeto.
            """;

    private final ChatClient chatClient;

    // Se inyecta ChatModel (y no ChatClient.Builder) para poder simularlo con Mockito en los tests.
    public AskService(ChatModel chatModel) {
        this.chatClient = ChatClient.builder(chatModel)
                .defaultSystem(SYSTEM_PROMPT)
                .build();
    }

    public String ask(String question) {
        return chatClient.prompt()
                .user(question)
                .call()
                .content();
    }
}
