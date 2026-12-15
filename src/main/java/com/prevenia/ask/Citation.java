package com.prevenia.ask;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Fuente de una respuesta. Sale siempre de los metadatos del fragmento guardado en la ingesta,
 * nunca del texto que genera el modelo.
 *
 * @param document nombre del fichero PDF
 * @param title    título legible del documento
 * @param page     página, empezando en 1
 * @param section  sección según los marcadores del PDF; solo si el PDF los tiene
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Citation(String document, String title, int page, String section) {
}
