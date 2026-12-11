package com.prevenia.ask;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AskController.class)
class AskControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AskService askService;

    @Test
    void answersAValidQuestionWithTheAnswerAndItsCitations() throws Exception {
        when(askService.ask("¿Qué es un EPI?")).thenReturn(new AskResponse(
                "Es un equipo de protección [ntp-715, p. 5].",
                List.of(new Citation("ntp-715.pdf", "NTP 715", 5, "Uso"))));

        mockMvc.perform(post("/api/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"¿Qué es un EPI?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Es un equipo de protección [ntp-715, p. 5]."))
                .andExpect(jsonPath("$.citations[0].document").value("ntp-715.pdf"))
                .andExpect(jsonPath("$.citations[0].title").value("NTP 715"))
                .andExpect(jsonPath("$.citations[0].page").value(5))
                .andExpect(jsonPath("$.citations[0].section").value("Uso"));
    }

    @Test
    void aCitationWithoutSectionOmitsTheField() throws Exception {
        when(askService.ask("¿Y esto?")).thenReturn(new AskResponse(
                "Respuesta.", List.of(new Citation("a.pdf", "A", 1, null))));

        mockMvc.perform(post("/api/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"¿Y esto?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.citations[0].section").doesNotExist());
    }

    @Test
    void theNotFoundAnswerHasAnEmptyCitationList() throws Exception {
        when(askService.ask("¿Capital de Francia?")).thenReturn(
                new AskResponse(AskService.NOT_FOUND_MESSAGE, List.of()));

        mockMvc.perform(post("/api/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"¿Capital de Francia?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("No lo encuentro en las guías cargadas"))
                .andExpect(jsonPath("$.citations").isEmpty());
    }

    @Test
    void rejectsABlankQuestionWithoutCallingTheService() throws Exception {
        mockMvc.perform(post("/api/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"   \"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(askService);
    }

    @Test
    void rejectsAMissingQuestion() throws Exception {
        mockMvc.perform(post("/api/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }
}
