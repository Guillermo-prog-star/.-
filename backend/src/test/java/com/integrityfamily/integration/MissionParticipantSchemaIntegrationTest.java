package com.integrityfamily.integration;

import com.integrityfamily.domain.EpistemicSource;
import com.integrityfamily.domain.FamilyMember;
import com.integrityfamily.domain.MissionAcceptance;
import com.integrityfamily.domain.SprintMission;
import com.integrityfamily.domain.SprintMissionParticipant;
import com.integrityfamily.domain.repository.SprintMissionParticipantRepository;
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
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.DriverManager;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * ADR-019 / V116 — la entidad {@link SprintMissionParticipant} contra el esquema que deja
 * Flyway, sin que Hibernate lo parchee ({@code ddl-auto=none}). Comprueba la migración, el
 * mapeo de columnas, la unicidad (misión, miembro) y el borrado en cascada con la misión.
 *
 * Las filas padre se insertan por JDBC con solo sus columnas NOT NULL: el objetivo es
 * validar V116, no el resto del esquema.
 */
@Tag("integration")
@SpringBootTest(properties = "spring.jpa.hibernate.ddl-auto=none")
@ActiveProfiles("integration-test")
@DisplayName("V116: participantes de misión sobre el esquema de Flyway (MySQL real)")
class MissionParticipantSchemaIntegrationTest {

    private static final String DB = "integrity_family_v116_test";
    private static final String ROOT_URL = "jdbc:mysql://localhost:3307/?useSSL=false&allowPublicKeyRetrieval=true";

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
            DriverManager.getConnection(ROOT_URL, "root", "root123").close();
        } catch (Exception e) {
            Assumptions.assumeTrue(false, "MySQL en localhost:3307 no disponible — test omitido");
        }
        try (var conn = DriverManager.getConnection(ROOT_URL, "root", "root123")) {
            conn.createStatement().execute("CREATE DATABASE IF NOT EXISTS " + DB
                    + " CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
        }
    }

    @AfterAll
    static void dropTestDatabase() {
        try (var conn = DriverManager.getConnection(ROOT_URL, "root", "root123")) {
            conn.createStatement().execute("DROP DATABASE IF EXISTS " + DB);
        } catch (Exception ignored) {
            // MySQL no disponible — nada que limpiar
        }
    }

    @Autowired PlatformTransactionManager txManager;
    @Autowired JdbcTemplate jdbc;
    @Autowired SprintMissionParticipantRepository participantRepository;
    @PersistenceContext EntityManager em;

    @MockBean RabbitTemplate rabbitTemplate;

    private long insert(String sql, Object... args) {
        jdbc.update(sql, args);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    @Test
    @DisplayName("guarda y lee una participación; (misión, miembro) es única; se borra con la misión")
    void participantRoundTripAgainstFlywaySchema() {
        TransactionTemplate tx = new TransactionTemplate(txManager);
        String suffix = String.valueOf(System.nanoTime());

        long[] ids = tx.execute(status -> {
            long familyId = insert("INSERT INTO families (name) VALUES (?)", "Familia V116 " + suffix);
            long anaId = insert("INSERT INTO family_members (family_id, full_name, role) VALUES (?, ?, 'MADRE')", familyId, "Ana");
            long sprintId = insert("INSERT INTO family_sprints (family_id, objective, risk_dimension, duration_days, "
                    + "start_date, end_date, status) VALUES (?, 'Cenar juntos', 'tiempos', 7, CURDATE(), CURDATE(), 'ACTIVE')", familyId);
            long missionId = insert("INSERT INTO sprint_missions (sprint_id, description, status) VALUES (?, 'Cena sin pantallas', 'PENDING')", sprintId);

            participantRepository.saveAndFlush(SprintMissionParticipant.builder()
                    .mission(em.getReference(SprintMission.class, missionId))
                    .member(em.getReference(FamilyMember.class, anaId))
                    .acceptance(MissionAcceptance.ACCEPTED)
                    .recordedSource(EpistemicSource.OBSERVED)
                    .recordedBy(em.getReference(FamilyMember.class, anaId))
                    .respondedAt(LocalDateTime.now())
                    .build());
            return new long[]{missionId, anaId, sprintId};
        });
        long missionId = ids[0], anaId = ids[1], sprintId = ids[2];

        // Lectura en una transacción nueva, con los valores tal como quedaron en las columnas
        List<SprintMissionParticipant> read = tx.execute(status -> {
            List<SprintMissionParticipant> list = participantRepository.findBySprintId(sprintId);
            list.forEach(p -> p.getMember().getFullName());   // inicializa dentro de la transacción
            return list;
        });
        assertThat(read).singleElement().satisfies(p -> {
            assertThat(p.getMember().getFullName()).isEqualTo("Ana");
            assertThat(p.getAcceptance()).isEqualTo(MissionAcceptance.ACCEPTED);
            assertThat(p.getRecordedSource()).isEqualTo(EpistemicSource.OBSERVED);
            assertThat(p.getRespondedAt()).isNotNull();
            assertThat(p.getCreatedAt()).isNotNull();
        });
        assertThat(jdbc.queryForObject("SELECT acceptance FROM sprint_mission_participants WHERE mission_id = ?",
                String.class, missionId)).isEqualTo("ACCEPTED");

        // Unicidad (misión, miembro)
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO sprint_mission_participants (mission_id, member_id) VALUES (?, ?)", missionId, anaId))
                .isInstanceOf(DataIntegrityViolationException.class);

        // DEFAULT 'PROPOSED' para filas nuevas sin respuesta
        long luisId = jdbc.queryForObject("SELECT family_id FROM family_members WHERE id = ?", Long.class, anaId);
        long luis = insert("INSERT INTO family_members (family_id, full_name, role) VALUES (?, 'Luis', 'PADRE')", luisId);
        jdbc.update("INSERT INTO sprint_mission_participants (mission_id, member_id) VALUES (?, ?)", missionId, luis);
        assertThat(jdbc.queryForObject("SELECT acceptance FROM sprint_mission_participants WHERE member_id = ?",
                String.class, luis)).isEqualTo("PROPOSED");

        // ON DELETE CASCADE con la misión
        jdbc.update("DELETE FROM sprint_missions WHERE id = ?", missionId);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sprint_mission_participants WHERE mission_id = ?",
                Integer.class, missionId)).isZero();
    }
}
