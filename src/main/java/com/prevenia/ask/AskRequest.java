package com.prevenia.ask;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Pregunta del usuario. El máximo de {@value #MAX_LENGTH} caracteres limita el coste de cada petición
 * (la pregunta se convierte en embedding y va al prompt) y es holgado para una duda de un operario.
 */
public record AskRequest(
        @NotBlank(message = "La pregunta no puede estar vacía")
        @Size(max = MAX_LENGTH, message = "La pregunta no puede superar los " + MAX_LENGTH + " caracteres")
        String question) {

    public static final int MAX_LENGTH = 500;
}
