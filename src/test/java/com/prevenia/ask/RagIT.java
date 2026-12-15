package com.prevenia.ask;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.prevenia.ingestion.PdfIngestionService;
import com.prevenia.support.AbstractPostgresIT;
import com.prevenia.support.ChatModelStubs;
import com.prevenia.support.TestPdfs;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * RAG de extremo a extremo con pgvector real. Los embeddings son falsos y deterministas: el mismo texto da el
 * mismo vector (similitud 1,0) y textos distintos dan vectores casi ortogonales (similitud ~0). Así una pregunta
 * idéntica a un fragmento lo recupera, y una pregunta sin relación no supera el umbral.
 */
class RagIT extends AbstractPostgresIT {

    private static final String SENTENCE_ON_PAGE_2 = "Las carretillas deben circular con la carga baja.";

    @Autowired
    private PdfIngestionService ingestion;

    @Autowired
    private AskService askService;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @TempDir
    Path dir;

    @BeforeEach
    void ingestATestGuide() throws Exception {
        jdbc.execute("TRUNCATE vector_store, ingested_document");
        Path pdf = TestPdfs.create(dir.resolve("guia-prueba.pdf"), "Guía de prueba",
                List.of("Carretillas@2"),
                "Texto de portada sin relación.", SENTENCE_ON_PAGE_2, "Las estanterías llevan placa de carga.");
        ingestion.ingest(pdf);
    }

    @Test
    void aQuestionMatchingAFragmentRetrievesItAndCitesItsPageFromTheMetadata() {
        ChatModelStubs.answering(chatModel, "Circulan con la carga baja [F1].");

        AskResponse response = askService.ask(SENTENCE_ON_PAGE_2);

        assertThat(response.answer()).isEqualTo("Circulan con la carga baja [guia-prueba, p. 2].");
        assertThat(response.citations()).containsExactly(
                new Citation("guia-prueba.pdf", "Guía de prueba", 2, "Carretillas"));

        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(prompt.capture());
        assertThat(prompt.getValue().getContents()).contains(SENTENCE_ON_PAGE_2);
    }

    @Test
    void anUnrelatedQuestionDoesNotPassTheThresholdAndTheModelIsNeverCalled() {
        AskResponse response = askService.ask("¿Cuál es la capital de Francia?");

        assertThat(response.answer()).isEqualTo("No lo encuentro en las guías cargadas");
        assertThat(response.citations()).isEmpty();
        verifyNoInteractions(chatModel);
    }

    @Test
    void theHttpEndpointReturnsTheAnswerWithItsCitations() throws Exception {
        ChatModelStubs.answering(chatModel, "Circulan con la carga baja [F1].");

        mockMvc.perform(post("/api/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"" + SENTENCE_ON_PAGE_2 + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Circulan con la carga baja [guia-prueba, p. 2]."))
                .andExpect(jsonPath("$.citations[0].page").value(2))
                .andExpect(jsonPath("$.citations[0].section").value("Carretillas"));
    }

    @Test
    void theHttpEndpointAnswersWithTheFixedMessageWhenNothingMatches() throws Exception {
        mockMvc.perform(post("/api/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"¿Cuál es la capital de Francia?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("No lo encuentro en las guías cargadas"))
                .andExpect(jsonPath("$.citations").isEmpty());

        verify(chatModel, org.mockito.Mockito.never()).call(any(Prompt.class));
    }

    @Test
    void streamingEndsWithTheSameAnswerAndCitationsAsThePlainEndpoint() throws Exception {
        ChatModelStubs.streaming(chatModel, "Circulan con la ", "carga baja [F", "1].");

        MvcResult started = mockMvc.perform(post("/api/ask/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"" + SENTENCE_ON_PAGE_2 + "\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();
        String body = mockMvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        assertThat(body).contains("event:token", "event:done");
        assertThat(body).contains("\"answer\":\"Circulan con la carga baja [guia-prueba, p. 2].\"");
        assertThat(body).contains("\"page\":2", "\"section\":\"Carretillas\"");
        assertThat(body).doesNotContain("[F1]");
    }

    @Test
    void streamingAnUnrelatedQuestionAnswersWithTheFixedMessageAndNeverCallsTheModel() throws Exception {
        MvcResult started = mockMvc.perform(post("/api/ask/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"¿Cuál es la capital de Francia?\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();
        String body = mockMvc.perform(asyncDispatch(started))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        assertThat(body).contains("event:done", "No lo encuentro en las guías cargadas").doesNotContain("event:token");
        verifyNoInteractions(chatModel);
    }
}
