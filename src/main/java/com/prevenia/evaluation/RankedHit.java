package com.prevenia.evaluation;

/** Un fragmento recuperado: de dónde viene y con qué similitud coseno (1 = idéntico). */
public record RankedHit(String document, int page, double score) {
}
