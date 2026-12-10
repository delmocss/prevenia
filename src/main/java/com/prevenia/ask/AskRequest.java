package com.prevenia.ask;

import jakarta.validation.constraints.NotBlank;

/**
 * Pregunta del usuario. La longitud máxima se añadirá en la fase 5 (límites del producto).
 */
public record AskRequest(@NotBlank(message = "La pregunta no puede estar vacía") String question) {
}
