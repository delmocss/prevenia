package com.prevenia.ask;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

import com.prevenia.support.ChatModelStubs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;

@ExtendWith(MockitoExtension.class)
class AskServiceTest {

    @Mock
    private ChatModel chatModel;

    @Test
    void returnsTheModelAnswer() {
        ChatModelStubs.answering(chatModel, "Usa guantes de protección.");

        String answer = new AskService(chatModel).ask("¿Qué EPI uso para mover cajas?");

        assertThat(answer).isEqualTo("Usa guantes de protección.");
    }

    @Test
    void sendsTheQuestionToTheModel() {
        ChatModelStubs.answering(chatModel, "ok");

        new AskService(chatModel).ask("¿Cuánto peso puedo levantar?");

        ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(captor.capture());
        assertThat(captor.getValue().getContents()).contains("¿Cuánto peso puedo levantar?");
    }
}
