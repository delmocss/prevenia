package com.prevenia.ask;

import java.util.List;

/**
 * @param answer    texto de la respuesta, con las citas en línea como "[documento, p. N]"
 * @param citations fuentes usadas; vacía cuando la respuesta es "No lo encuentro en las guías cargadas"
 */
public record AskResponse(String answer, List<Citation> citations) {
}
