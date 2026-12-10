package com.prevenia.ask;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Parámetros de la recuperación. Los valores por defecto son un punto de partida sin evaluar:
 * la fase 4 elige k y el umbral midiendo recall@k.
 *
 * @param topK                 cuántos fragmentos se recuperan como máximo
 * @param similarityThreshold  similitud coseno mínima (0 a 1); por debajo, el fragmento no cuenta
 */
@Validated
@ConfigurationProperties(prefix = "prevenia.rag")
public record RagProperties(
        @DefaultValue("5") @Min(1) int topK,
        @DefaultValue("0.5") @DecimalMin("0.0") @DecimalMax("1.0") double similarityThreshold) {
}
