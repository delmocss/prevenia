package com.prevenia.ask;

import jakarta.validation.Valid;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/api")
public class AskController {

    private static final Logger log = LoggerFactory.getLogger(AskController.class);
    static final String STREAM_ERROR_MESSAGE = "No se pudo generar la respuesta. Inténtalo de nuevo en unos segundos.";

    private final AskService askService;

    public AskController(AskService askService) {
        this.askService = askService;
    }

    /** Respuesta completa de golpe. */
    @PostMapping("/ask")
    public AskResponse ask(@Valid @RequestBody AskRequest request) {
        return askService.ask(request.question());
    }

    /**
     * Respuesta en streaming (Server-Sent Events). Se usa POST, y no GET, para no meter la pregunta en la URL;
     * por eso el cliente la lee con {@code fetch} y no con {@code EventSource}.
     * <p>
     * Eventos: {@code token} ({"text": "..."}, varios), {@code done} (la respuesta definitiva con sus citas)
     * y, solo si algo falla, {@code error} ({"message": "..."}) en lugar de {@code done}.
     */
    @PostMapping(path = "/ask/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<Object>> askStream(@Valid @RequestBody AskRequest request) {
        return askService.askStream(request.question())
                .map(AskController::toServerSentEvent)
                .onErrorResume(error -> {
                    // El detalle técnico se queda en el log: al usuario solo le llega un mensaje genérico.
                    log.error("Falló la respuesta en streaming", error);
                    return Flux.just(ServerSentEvent.<Object>builder()
                            .event("error")
                            .data(Map.of("message", STREAM_ERROR_MESSAGE))
                            .build());
                });
    }

    private static ServerSentEvent<Object> toServerSentEvent(StreamEvent event) {
        return switch (event) {
            case StreamEvent.Token token -> ServerSentEvent.<Object>builder()
                    .event("token").data(Map.of("text", token.text())).build();
            case StreamEvent.Done done -> ServerSentEvent.<Object>builder()
                    .event("done").data(done.response()).build();
        };
    }
}
