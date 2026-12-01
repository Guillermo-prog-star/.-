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
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.DriverManager;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * ADR-020, corte C — criterio de aceptación contra MySQL real.
 *
 * Antes del corte C (falla 2): un paso cuyo colaborador {@code @Transactional} (REQUIRED)
 * lanzaba marcaba rollback-only la transacción compartida de finalize(); el commit lanzaba
 * {@code UnexpectedRollbackException} y se perdía todo, diagnóstico incluido.
 *
 * Con el corte C los pasos corren tras el commit, cada uno en REQUIRES_NEW: el commit de
 * finalize() no lanza, el diagnóstico y los pasos sanos se confirman, y el paso fallido no
 * deja rastro (ni su fila nueva ni su cambio sucio sobre la evaluación).
 */
@Tag("integration")
@SpringBootTest
@ActiveProfiles("integration-test")
@DisplayName("ADR-020 C: un paso que falla no revierte el diagnóstico ni a sus vecinos (MySQL real)")
class PostFinalizationIsolationIntegrationTest {

    private static final String DB = "integrity_family_postfinal_test";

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
    @DisplayName("Paso fallido entre dos sanos: commit limpio, diagnóstico y vecinos confirmados, fallido sin rastro")
    void aFailingStepIsIsolatedFromNeighboursAndFromTheDiagnosis() {
        String suffix = String.valueOf(System.nanoTime());
        String codeA = "PF-A-" + suffix, codeB = "PF-B-" + suffix, codeC = "PF-C-" + suffix;
        Long[] evaluationId = new Long[1];

        TransactionTemplate outer = new TransactionTemplate(txManager);

        // Antes del corte C este commit lanzaba UnexpectedRollbackException
        assertThatCode(() -> outer.executeWithoutResult(status -> {
            Family owner = familyRepository.save(family("Familia dueña", "PF-OWNER-" + suffix));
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
                    step("C_sano",    ctx -> em.persist(family("Paso C", codeC)))),
                    txManager, evaluationRepository);

            pipeline.run(new PostFinalizationContext(evaluation, null));
        })).doesNotThrowAnyException();

        // Leído en una transacción nueva
        assertThat(evaluationRepository.findById(evaluationId[0])).as("diagnóstico confirmado").isPresent();
        assertThat(familyRepository.existsByFamilyCode(codeA)).as("paso A (anterior al fallo) confirmado").isTrue();
        assertThat(familyRepository.existsByFamilyCode(codeC)).as("paso C (posterior al fallo) confirmado").isTrue();
        assertThat(familyRepository.existsByFamilyCode(codeB)).as("fila escrita por el paso fallido NO se filtra").isFalse();
        assertThat(evaluationRepository.findById(evaluationId[0]).orElseThrow().getRiskLevel())
                .as("cambio sucio del paso fallido NO se filtra al diagnóstico")
                .isEqualTo("MODERADO");
    }
}
