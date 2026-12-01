package com.integrityfamily.evaluation.service.post;

import com.integrityfamily.common.event.AfterCommit;
import com.integrityfamily.domain.Evaluation;
import com.integrityfamily.domain.repository.EvaluationRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

/**
 * Ejecuta los {@link PostFinalizationStep} en orden DESPUÉS del commit de quien
 * llama, cada uno en su propia transacción (ADR-020, corte C). Spring inyecta la
 * lista ya ordenada por {@code @Order}.
 *
 * <h3>Por qué</h3>
 * Antes los pasos corrían dentro de la transacción de {@code finalize()} y llamaban a
 * servicios {@code @Transactional} (REQUIRED) que se unían a ella. Si uno lanzaba,
 * marcaba la transacción compartida como {@code rollback-only}: aunque el pipeline
 * capturara la excepción, el commit lanzaba {@code UnexpectedRollbackException} y se
 * perdía el diagnóstico completo (falla 2, observada contra MySQL real; hoy la
 * cubre {@code PostFinalizationIsolationIntegrationTest}).
 *
 * <h3>Cómo</h3>
 * <ul>
 *   <li>{@link #run} no ejecuta nada: registra un único {@code afterCommit}. Si la
 *       transacción de quien llama hace rollback, ningún paso corre (ni se publica
 *       {@code evaluation.completed}).</li>
 *   <li>Tras el commit, cada paso corre en {@code PROPAGATION_REQUIRES_NEW}. Un paso que
 *       falla revierte solo su transacción; el diagnóstico ya está confirmado y los
 *       demás pasos siguen.</li>
 *   <li>Cada paso recibe la evaluación recargada por id dentro de su transacción: la
 *       entidad de {@code finalize()} queda desasociada tras el commit y varios pasos
 *       recorren relaciones perezosas (p. ej. {@code getAnswers()}).</li>
 * </ul>
 *
 * El {@code afterCommit} corre en el hilo de la petición antes de devolver la
 * respuesta: lo que ve el cliente no cambia (ADR-020, V1). Un savepoint por paso se
 * descartó: ver ADR-020, "Alternativa descartada".
 */
@Slf4j
@Component
public class PostFinalizationPipeline {

    private final List<PostFinalizationStep> steps;
    private final TransactionTemplate stepTransaction;
    private final EvaluationRepository evaluationRepository;

    public PostFinalizationPipeline(List<PostFinalizationStep> steps,
                                    PlatformTransactionManager transactionManager,
                                    EvaluationRepository evaluationRepository) {
        this.steps = steps;
        this.evaluationRepository = evaluationRepository;
        this.stepTransaction = new TransactionTemplate(transactionManager);
        this.stepTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Programa los pasos para después del commit (de inmediato si no hay transacción activa). */
    public void run(PostFinalizationContext ctx) {
        Long evaluationId = ctx.evaluation().getId();
        AfterCommit.run(() -> runSteps(ctx, evaluationId));
    }

    private void runSteps(PostFinalizationContext ctx, Long evaluationId) {
        for (PostFinalizationStep step : steps) {
            try {
                stepTransaction.executeWithoutResult(status -> {
                    if (evaluationId != null) {
                        Evaluation fresh = evaluationRepository.findById(evaluationId)
                                .orElseThrow(() -> new IllegalStateException(
                                        "Evaluación " + evaluationId + " no encontrada tras el commit"));
                        ctx.bindEvaluation(fresh);
                    }
                    runStep(step, ctx);
                });
            } catch (Exception e) {
                // Nunca se propaga: el diagnóstico ya está confirmado y una excepción en
                // afterCommit llegaría al cliente como error de una operación que sí ocurrió.
                Throwable cause = e instanceof StepFailure && e.getCause() != null ? e.getCause() : e;
                log.error("⚠️ [EVALUATION][{}] Paso omitido y revertido (no bloqueante para la evaluación): {}",
                        step.name(), cause.getMessage());
            }
        }
    }

    private static void runStep(PostFinalizationStep step, PostFinalizationContext ctx) {
        try {
            step.execute(ctx);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new StepFailure(e);   // TransactionTemplate no admite excepciones comprobadas
        }
    }

    private static final class StepFailure extends RuntimeException {
        StepFailure(Throwable cause) { super(cause); }
    }
}
