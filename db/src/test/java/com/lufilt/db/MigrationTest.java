package com.lufilt.db;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 빈 PG18에 db/migration을 운영과 같이 마이그레이션 계정(lufilt_migrator)으로 적용한다.
 * 설계: docs/design/core-3.3-db-rules.md
 */
@Testcontainers
class MigrationTest {

    static final String MIGRATOR = "lufilt_migrator";
    static final String MIGRATOR_PASSWORD = UUID.randomUUID().toString();

    static final List<String> BATCH_TABLES = List.of(
            "batch_job_instance", "batch_job_execution", "batch_job_execution_params",
            "batch_step_execution", "batch_step_execution_context", "batch_job_execution_context");
    static final List<String> BATCH_SEQUENCES = List.of(
            "batch_step_execution_seq", "batch_job_execution_seq", "batch_job_instance_seq");

    @Container
    static final PostgreSQLContainer PG = new PostgreSQLContainer("postgres:18");

    static Flyway flyway;

    @BeforeAll
    static void migrate() throws SQLException {
        // 운영처럼 마이그레이션 계정이 DB 소유자이고 CREATEROLE을 가짐(슈퍼유저 아님)
        try (Connection c = superuser()) {
            c.createStatement().execute(
                    "CREATE ROLE " + MIGRATOR + " LOGIN CREATEROLE PASSWORD '" + MIGRATOR_PASSWORD + "'");
            c.createStatement().execute("ALTER DATABASE " + PG.getDatabaseName() + " OWNER TO " + MIGRATOR);
        }
        flyway = Flyway.configure()
                .dataSource(PG.getJdbcUrl(), MIGRATOR, MIGRATOR_PASSWORD)
                .locations("filesystem:" + System.getProperty("lufilt.migrationDir"))
                .load();
        flyway.migrate();
    }

    @Test
    void V1과_V2가_모두_성공() {
        var applied = Arrays.stream(flyway.info().applied()).toList();

        assertEquals(List.of("1", "2"), applied.stream().map(m -> m.getVersion().getVersion()).toList());
        assertTrue(applied.stream().allMatch(m -> m.getState() == MigrationState.SUCCESS));
        assertEquals(0, flyway.info().pending().length);
    }

    @Test
    void 배치_메타_테이블과_시퀀스는_batch_스키마에_있다() throws SQLException {
        try (Connection c = superuser()) {
            for (String t : BATCH_TABLES) {
                assertTrue(exists(c, "SELECT 1 FROM pg_tables WHERE schemaname = 'batch' AND tablename = '" + t + "'"), t);
            }
            for (String s : BATCH_SEQUENCES) {
                assertTrue(exists(c, "SELECT 1 FROM pg_sequences WHERE schemaname = 'batch' AND sequencename = '" + s + "'"), s);
            }
            assertFalse(exists(c, "SELECT 1 FROM pg_tables WHERE schemaname = 'public' AND tablename LIKE 'batch\\_%'"));
        }
    }

    @Test
    void lufilt_worker만_배치_메타_테이블을_읽고_쓴다() throws SQLException {
        try (Connection c = superuser()) {
            for (String t : BATCH_TABLES) {
                assertTrue(privilege(c, "has_table_privilege('lufilt_worker', 'batch." + t + "', 'SELECT,INSERT,UPDATE,DELETE')"), t);
            }
            for (String s : BATCH_SEQUENCES) {
                assertTrue(privilege(c, "has_sequence_privilege('lufilt_worker', 'batch." + s + "', 'USAGE')"), s);
            }
            for (String role : List.of("lufilt_api", "lufilt_collector")) {
                assertFalse(privilege(c, "has_schema_privilege('" + role + "', 'batch', 'USAGE')"), role);
            }
        }
    }

    static Connection superuser() throws SQLException {
        return DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
    }

    static boolean exists(Connection c, String sql) throws SQLException {
        try (var rs = c.createStatement().executeQuery(sql)) {
            return rs.next();
        }
    }

    static boolean privilege(Connection c, String expr) throws SQLException {
        try (var rs = c.createStatement().executeQuery("SELECT " + expr)) {
            rs.next();
            return rs.getBoolean(1);
        }
    }
}
