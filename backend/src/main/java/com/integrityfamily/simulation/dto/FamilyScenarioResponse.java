package com.integrityfamily.simulation.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Proyección de tres escenarios familiares condicionales.
 *
 * Muestra futuros plausibles para que la familia comprenda que
 * el resultado depende de sus decisiones, no está predeterminado.
 * Es una extrapolación con coeficientes supuestos: no lleva probabilidades
 * y declara sus supuestos en {@link #assumptions()}.
 */
public record FamilyScenarioResponse(

    Long familyId,

    /** ICF actual en el momento de la proyección. */
    double icfBaseline,

    /** Escenario A — sin intervención: la tendencia actual continúa. */
    Scenario scenarioA,

    /** Escenario B — cumpliendo misiones actuales: adherencia normal. */
    Scenario scenarioB,

    /** Escenario C — intervención intensiva: máximo compromiso. */
    Scenario scenarioC,

    /** Mensaje clave que resume la bifurcación de futuros posibles. */
    String pivotMessage,

    /** Sugerencia de cuándo revisar la trayectoria (no un plazo clínico). */
    String opportunityWindow,

    /** Evaluaciones finalizadas usadas para la tendencia (0 = no hay tendencia real). */
    int evaluationsUsed,

    /** Supuestos del modelo, en lenguaje para la familia. Siempre se muestran. */
    List<String> assumptions,

    LocalDateTime generatedAt

) {

    public record Scenario(
        String label,               // "Sin intervención" | "Misiones actuales" | "Intervención intensiva"
        String code,                // A | B | C
        String direction,           // DECLINE | STABLE | IMPROVE | STRONG_IMPROVE

        /** Proyección ICF a 4, 8 y 12 semanas. */
        ProjectionPoint week4,
        ProjectionPoint week8,
        ProjectionPoint week12,

        /** Proyección por dimensión al final del periodo (12 semanas). */
        DimensionProjection emociones,
        DimensionProjection comunicacion,
        DimensionProjection habitos,
        DimensionProjection tiempos,

        /** Riesgo estimado al final del periodo. */
        String estimatedRiskLevel,

        /** Narración del escenario en lenguaje comprensible. */
        String narrative,

        /** Qué debe hacer la familia para que este escenario ocurra (o se evite). */
        List<String> keyActions
    ) {}

    public record ProjectionPoint(
        int weekNumber,
        double icfProjected,
        double icfMin,              // margen fijo del modelo, no intervalo de confianza
        double icfMax,
        String riskLevel
    ) {}

    public record DimensionProjection(
        String dimension,
        double currentScore,
        double projectedScore,
        double delta,
        String direction
    ) {}
}
