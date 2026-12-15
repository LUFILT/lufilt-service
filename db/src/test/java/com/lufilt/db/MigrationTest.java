package com.lufilt.db;

import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 빈 PG18에 db/migration을 마이그레이션 계정으로 적용한 결과를 확인한다(적용 방식은 MigratedPostgres).
 * 설계: docs/design/core-3.3-db-rules.md
 */
class MigrationTest {

    static final List<String> BATCH_TABLES = List.of(
            "batch_job_instance", "batch_job_execution", "batch_job_execution_params",
            "batch_step_execution", "batch_step_execution_context", "batch_job_execution_context");
    static final List<String> BATCH_SEQUENCES = List.of(
            "batch_step_execution_seq", "batch_job_execution_seq", "batch_job_instance_seq");
    static final List<String> PIPELINE_SCHEMAS = List.of("collection", "discovery", "signal", "analysis");
    static final List<String> API_SCHEMAS = List.of("query", "account", "admin", "billing");

    final JdbcClient db = JdbcClient.create(MigratedPostgres.superuser());

    @Test
    void V1과_V2가_모두_성공() {
        var info = MigratedPostgres.flyway().info();

        assertThat(info.applied())
                .extracting(m -> m.getVersion().getVersion())
                .containsExactly("1", "2");
        assertThat(info.applied()).extracting(MigrationInfo::getState).containsOnly(MigrationState.SUCCESS);
        assertThat(info.pending()).isEmpty();
    }

    @Test
    void 마이그레이션_계정은_운영처럼_CREATEROLE이_없다() {
        // CREATEROLE이 있으면 V1이 역할을 새로 만들어도 테스트는 통과하고 운영(PreSync Job)에서만 실패한다
        assertThat(db.sql("SELECT rolcreaterole FROM pg_roles WHERE rolname = ?")
                .param(MigratedPostgres.MIGRATOR).query(Boolean.class).single())
                .isFalse();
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
    void lufilt_pipeline만_배치_메타_테이블을_읽고_쓴다() {
        assertThat(BATCH_TABLES).allSatisfy(t -> assertThat(
                db.sql("SELECT has_table_privilege('lufilt_pipeline', ?::text, 'SELECT,INSERT,UPDATE,DELETE')")
                        .param("batch." + t).query(Boolean.class).single())
                .as(t).isTrue());
        assertThat(BATCH_SEQUENCES).allSatisfy(s -> assertThat(
                db.sql("SELECT has_sequence_privilege('lufilt_pipeline', ?::text, 'USAGE')")
                        .param("batch." + s).query(Boolean.class).single())
                .as(s).isTrue());
        assertThat(hasSchemaUsage("lufilt_api", "batch")).isFalse();
    }

    @Test
    void 서비스_역할은_자기_스키마만_쓴다() {
        assertThat(PIPELINE_SCHEMAS).allSatisfy(s -> {
            assertThat(hasSchemaUsage("lufilt_pipeline", s)).as("lufilt_pipeline, " + s).isTrue();
            assertThat(hasSchemaUsage("lufilt_api", s)).as("lufilt_api, " + s).isFalse();
        });
        assertThat(API_SCHEMAS).allSatisfy(s -> {
            assertThat(hasSchemaUsage("lufilt_api", s)).as("lufilt_api, " + s).isTrue();
            assertThat(hasSchemaUsage("lufilt_pipeline", s)).as("lufilt_pipeline, " + s).isFalse();
        });
    }

    @Test
    void 서비스_간_조회_뷰는_없다() {
        assertThat(db.sql("SELECT schemaname || '.' || viewname FROM pg_views WHERE viewname LIKE '%\\_v1'")
                .query(String.class).list())
                .isEmpty();
    }

    @Test
    void 해시태그_주제는_FK로_건다() {
        assertThat(db.sql("""
                        SELECT confrelid::regclass::text FROM pg_constraint
                        WHERE conrelid = 'collection.ig_hashtag'::regclass AND conname = 'fk_ig_hashtag_topic'
                        """)
                .query(String.class).list())
                .containsExactly("discovery.topic");
    }

    private boolean hasSchemaUsage(String role, String schema) {
        return db.sql("SELECT has_schema_privilege(?::name, ?::text, 'USAGE')")
                .param(role).param(schema).query(Boolean.class).single();
    }
}
