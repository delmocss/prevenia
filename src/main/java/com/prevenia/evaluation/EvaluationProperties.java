package com.prevenia.evaluation;

import jakarta.validation.constraints.Min;
import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** Rutas y parámetros del runner de evaluación (perfil "eval"). Nunca se usa en CI. */
@Validated
@ConfigurationProperties(prefix = "prevenia.evaluation")
public record EvaluationProperties(
        @DefaultValue("data/eval/preguntas.json") Path questionsFile,
        @DefaultValue("data/eval/resultados.json") Path resultsFile,
        @DefaultValue("docs/evaluacion.md") Path reportFile,
        @DefaultValue("10") @Min(1) int maxK,
        @DefaultValue("5") @Min(1) int thresholdK) {
}
