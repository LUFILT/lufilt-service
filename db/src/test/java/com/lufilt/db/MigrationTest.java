package com.lufilt.db;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 빈 PG18에 db/migration을 마이그레이션 계정으로 적용한 결과를 확인한다(적용 방식은 MigratedPostgres).
 * 설계: docs/design/core-3.3-db-rules.md
 */
@Testcontainers
class MigrationTest {

    static final List<String> BATCH_TABLES = List.of(
            "batch_job_instance", "batch_job_execution", "batch_job_execution_params",
            "batch_step_execution", "batch_step_execution_context", "batch_job_execution_context");
    static final List<String> BATCH_SEQUENCES = List.of(
            "batch_step_execution_seq", "batch_job_execution_seq", "batch_job_instance_seq");

    @Container
    static final PostgreSQLContainer PG = MigratedPostgres.container();

    static Flyway flyway;
    static JdbcClient db;

    @BeforeAll
    static void migrate() {
        flyway = MigratedPostgres.migrate(PG);
        db = MigratedPostgres.superuser(PG);
    }

    @Test
    void V1과_V2가_모두_성공() {
        var info = flyway.info();

        assertThat(info.applied())
                .extracting(m -> m.getVersion().getVersion())
                .containsExactly("1", "2");
        assertThat(info.applied()).extracting(MigrationInfo::getState).containsOnly(MigrationState.SUCCESS);
        assertThat(info.pending()).isEmpty();
    }

    @Test
    void 배치_메타_테이블과_시퀀스는_batch_스키마에_있다() {
        assertThat(db.sql("SELECT tablename FROM pg_tables WHERE schemaname = 'batch'").query(String.class).list())
                .containsExactlyInAnyOrderElementsOf(BATCH_TABLES);
        assertThat(db.sql("SELECT sequencename FROM pg_sequences WHERE schemaname = 'batch'").query(String.class).list())
                .containsExactlyInAnyOrderElementsOf(BATCH_SEQUENCES);
        assertThat(db.sql("SELECT count(*) FROM pg_tables WHERE schemaname = 'public' AND tablename LIKE 'batch\\_%'")
                .query(Long.class).single())
                .isZero();
    }

    @Test
    void lufilt_worker만_배치_메타_테이블을_읽고_쓴다() {
        assertThat(BATCH_TABLES).allSatisfy(t -> assertThat(
                db.sql("SELECT has_table_privilege('lufilt_worker', ?::text, 'SELECT,INSERT,UPDATE,DELETE')")
                        .param("batch." + t).query(Boolean.class).single())
                .as(t).isTrue());
        assertThat(BATCH_SEQUENCES).allSatisfy(s -> assertThat(
                db.sql("SELECT has_sequence_privilege('lufilt_worker', ?::text, 'USAGE')")
                        .param("batch." + s).query(Boolean.class).single())
                .as(s).isTrue());
        assertThat(List.of("lufilt_api", "lufilt_collector")).allSatisfy(role -> assertThat(
                db.sql("SELECT has_schema_privilege(?::name, 'batch', 'USAGE')")
                        .param(role).query(Boolean.class).single())
                .as(role).isFalse());
    }
}
