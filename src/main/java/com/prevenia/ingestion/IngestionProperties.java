package com.prevenia.ingestion;

import java.nio.file.Path;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Parámetros de la ingesta. El tamaño del fragmento y el solapamiento son configurables
 * porque la fase 4 los elegirá midiendo recall@k.
 */
@Validated
@ConfigurationProperties(prefix = "prevenia.ingestion")
public record IngestionProperties(
        @DefaultValue("data/guias") Path guidesDir,
        @DefaultValue("1000") @Min(100) int chunkSize,
        @DefaultValue("150") @Min(0) int chunkOverlap) {

    public IngestionProperties {
        if (chunkOverlap >= chunkSize) {
            throw new IllegalArgumentException("chunk-overlap debe ser menor que chunk-size");
        }
    }
}
