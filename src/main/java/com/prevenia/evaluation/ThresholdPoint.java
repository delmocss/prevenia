package com.prevenia.evaluation;

/**
 * Efecto de un umbral de similitud, con valores entre 0 y 1.
 *
 * @param answerableCorrect       preguntas con respuesta en las que, tras el umbral, aparece la página correcta
 * @param answerableRejected      preguntas con respuesta que el umbral deja sin ningún fragmento (rechazo indebido)
 * @param unanswerableRejected    preguntas sin respuesta que el umbral rechaza (lo deseado)
 */
public record ThresholdPoint(
        double threshold, double answerableCorrect, double answerableRejected, double unanswerableRejected) {
}
