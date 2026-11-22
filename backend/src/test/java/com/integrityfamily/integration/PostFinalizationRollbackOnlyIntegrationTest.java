package com.integrityfamily.integration;

import com.integrityfamily.domain.Evaluation;
import com.integrityfamily.domain.EvaluationStatus;
import com.integrityfamily.domain.Family;
import com.integrityfamily.domain.repository.EvaluationRepository;
import com.integrityfamily.domain.repository.FamilyRepository;
import com.integrityfamily.evaluation.service.post.PostFinalizationContext;
import com.integrityfamily.evaluation.service.post.PostFinalizationPipeline;
import com.integrityfamily.evaluation.service.post.PostFinalizationStep;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.DriverManager;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * ADR-020 — reproducción de la falla 2 ("aislamiento aparente") contra MySQL real.
 *
 * Un paso cuyo colaborador {@code @Transactional} (REQUIRED) lanza marca la transacción
 * compartida de finalize() como rollback-only. El pipeline del corte B captura la excepción,
 * pero el commit lanza {@code UnexpectedRollbackException} y se pierde TODO: los pasos sanos
 * y el propio diagnóstico.
 *
 * Este test fija el comportamiento ACTUAL (falla 2 presente). Es el criterio de aceptación
 * del corte C: cuando se implemente, se invierten las aserciones (commit sin excepción, pasos
 * vecinos y diagnóstico confirmados, el paso fallido sin rastro).
 *
 * Se descartó resolverlo con un savepoint por paso (PROPAGATION_NESTED), ver ADR-020,
 * "Alternativa descartada".
 */
@Tag("integration")
@SpringBootTest
@ActiveProfiles("integration-test")
@DisplayName("ADR-020 falla 2: un paso que falla revierte el diagnóstico completo (MySQL real)")
class PostFinalizationRollbackOnlyIntegrationTest {

    private static final String DB = "integrity_family_falla2_test";

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",
                () -> "jdbc:mysql://localhost:3307/" + DB +
                      "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=America/Bogota" +
                      "&createDatabaseIfNotExist=true&connectionCollation=utf8mb4_unicode_ci");
        registry.add("spring.datasource.username", () -> "root");
        registry.add("spring.datasource.password", () -> "root123");
        registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
    }

    @BeforeAll
    static void createTestDatabase() throws Exception {
        try {
            DriverManager.getConnection(
                    "jdbc:mysql://localhost:3307/?useSSL=false&allowPublicKeyRetrieval=true",
                    "root", "root123").close();
        } catch (Exception e) {
            Assumptions.assumeTrue(false, "MySQL en localhost:3307 no disponible — test omitido");
        }
        try (var conn = DriverManager.getConnection(
                "jdbc:mysql://localhost:3307/?useSSL=false&allowPublicKeyRetrieval=true", "root", "root123")) {
            conn.createStatement().execute("CREATE DATABASE IF NOT EXISTS " + DB
                    + " CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
            conn.createStatement().execute("ALTER DATABASE " + DB + " COLLATE utf8mb4_unicode_ci");
        }
    }

    @AfterAll
    static void dropTestDatabase() {
        try (var conn = DriverManager.getConnection(
                "jdbc:mysql://localhost:3307/?useSSL=false&allowPublicKeyRetrieval=true", "root", "root123")) {
            conn.createStatement().execute("DROP DATABASE IF EXISTS " + DB);
        } catch (Exception ignored) {
            // MySQL no disponible — nada que limpiar
        }
    }

    /** Colaborador @Transactional (REQUIRED): se une a la transacción de quien lo llama. */
    @TestConfiguration
    static class Config {
        @Bean
        FailingCollaborator failingCollaborator() { return new FailingCollaborator(); }
    }

    public static class FailingCollaborator {
        @PersistenceContext EntityManager em;

        /** Deja escrituras pendientes en la sesión (una fila nueva y un cambio sucio) y lanza. */
        @Transactional
        public void writeThenFail(Evaluation evaluation, String familyCode) {
            Family leaked = new Family();
            leaked.setName("Paso fallido");
            leaked.setFamilyCode(familyCode);
            em.persist(leaked);                       // INSERT pendiente en la action queue
            evaluation.setRiskLevel("POISON");        // UPDATE pendiente (entidad gestionada sucia)
            throw new IllegalStateException("fallo simulado de un colaborador");
        }
    }

    @Autowired PlatformTransactionManager txManager;
    @Autowired FamilyRepository familyRepository;
    @Autowired EvaluationRepository evaluationRepository;
    @Autowired FailingCollaborator failingCollaborator;
    @PersistenceContext EntityManager em;

    // RabbitMQ es infraestructura externa — no hace parte de lo que se prueba
    @MockBean RabbitTemplate rabbitTemplate;

    private static PostFinalizationStep step(String name, java.util.function.Consumer<PostFinalizationContext> body) {
        return new PostFinalizationStep() {
            @Override public String name() { return name; }
            @Override public void execute(PostFinalizationContext ctx) { body.accept(ctx); }
        };
    }

    private static Family family(String name, String code) {
        Family f = new Family();
        f.setName(name);
        f.setFamilyCode(code);
        return f;
    }

    @Test
    @DisplayName("Paso fallido entre dos sanos: el commit lanza UnexpectedRollbackException y no se confirma nada")
    void aFailingStepRollsBackTheWholeFinalization() {
        String suffix = String.valueOf(System.nanoTime());
        String codeA = "F2-A-" + suffix, codeB = "F2-B-" + suffix, codeC = "F2-C-" + suffix;
        Long[] evaluationId = new Long[1];

        TransactionTemplate outer = new TransactionTemplate(txManager);

        assertThatThrownBy(() -> outer.executeWithoutResult(status -> {
            Family owner = familyRepository.save(family("Familia dueña", "F2-OWNER-" + suffix));
            Evaluation evaluation = Evaluation.builder()
                    .family(owner)
                    .status(EvaluationStatus.FINALIZED)
                    .riskLevel("MODERADO")
                    .icf(50.0)
                    .startedAt(LocalDateTime.now())
                    .finalizedAt(LocalDateTime.now())
                    .build();
            evaluation = evaluationRepository.save(evaluation);
            evaluationId[0] = evaluation.getId();

            PostFinalizationPipeline pipeline = new PostFinalizationPipeline(List.of(
                    step("A_sano",    ctx -> em.persist(family("Paso A", codeA))),
                    step("B_fallido", ctx -> failingCollaborator.writeThenFail(ctx.evaluation(), codeB)),
                    step("C_sano",    ctx -> em.persist(family("Paso C", codeC)))));

            // El pipeline se traga la excepción del paso B: aquí no lanza nada...
            pipeline.run(new PostFinalizationContext(evaluation, null));
        }))
                // ...pero la transacción quedó rollback-only y el commit falla
                .isInstanceOf(UnexpectedRollbackException.class);

        // Leído en una transacción nueva: no se confirmó nada
        assertThat(evaluationId[0]).as("la evaluación llegó a tener id dentro de la transacción").isNotNull();
        assertThat(evaluationRepository.findById(evaluationId[0])).as("diagnóstico perdido").isEmpty();
        assertThat(familyRepository.existsByFamilyCode(codeA)).as("paso A (sano) perdido").isFalse();
        assertThat(familyRepository.existsByFamilyCode(codeC)).as("paso C (sano) perdido").isFalse();
        assertThat(familyRepository.existsByFamilyCode(codeB)).as("paso B (fallido) revertido").isFalse();
    }
}
