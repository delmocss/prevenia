package com.prevenia.ask;

/** Lo que emite la respuesta en streaming: trozos de texto y, al final, la respuesta definitiva. */
public sealed interface StreamEvent {

    /** Un trozo de texto ya limpio (sin razonamiento interno y con las citas reescritas). */
    record Token(String text) implements StreamEvent {
    }

    /** La respuesta autoritativa: misma que devolvería {@code POST /api/ask}. El cliente sustituye el texto por esta. */
    record Done(AskResponse response) implements StreamEvent {
    }
}
