package com.integrityfamily.twin.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDateTime;
import java.util.List;

public record DigitalTwinDto(
    Long   familyId,
    String familyName,

    // Huella conductual única
    String behavioralSignature,
    String communicationPattern,
    double resilienceIndex,
    String bondingRhythm,
    String dominantStrength,
    String dominantVulnerability,
    String dataRichness,

    // Métricas del ciclo familiar
    Integer avgDaysBetweenCrises,
    Integer avgRecoveryDays,
    String  peakActivityDay,

    // Patrones detectados
    List<DetectedPattern> detectedPatterns,

    // Correlaciones
    List<Correlation> correlations,

    // Predicciones activas
    List<PredictionDto> activePredictions,

    LocalDateTime computedAt
) {
    /**
     * Patrón observado en los datos de la familia. Sin porcentaje de "certeza": la regla que lo
     * detecta es una heurística, no un modelo calibrado. {@code ignoreUnknown}: los perfiles
     * guardados antes de este cambio traen {@code confidence} en el JSON de {@code detected_patterns}.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DetectedPattern(
        String pattern,
        int    frequency,
        String description
    ) {}

    /**
     * Dos cosas que aparecen juntas en los datos de la familia. NO es una correlación estadística
     * ni implica causa; por eso no lleva porcentaje ni desfase en días (eran valores fijos).
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Correlation(
        String trigger,
        String effect
    ) {}

    public record PredictionDto(
        Long   id,
        String predictionType,
        String title,
        String description,
        String timeHorizon,
        String recommendedAction,
        String status
    ) {}
}
