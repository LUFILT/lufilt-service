package com.lufilt.db;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * 서비스 로그인 계정 권한 검증. 로그인 계정은 인프라 방식대로 만든다:
 * {@code CREATE ROLE <계정> LOGIN PASSWORD ...; GRANT <서비스 역할> TO <계정>;}
 * 역할·권한 자체는 V1에 있고, 여기서는 마이그레이션 계정으로 적용한 결과가 의도대로인지만 본다.
 * 설계: docs/design/core-3.3-db-rules.md
 */
@Testcontainers
class ServiceRoleTest {

    /** 권한 부족 SQLSTATE(insufficient_privilege) */
    static final String DENIED = "42501";

    static final String COLLECTOR = "lufilt_collector";
    static final String WORKER = "lufilt_worker";
    static final String API = "lufilt_api";
    static final List<String> SERVICES = List.of(COLLECTOR, WORKER, API);

    /** 서비스마다 outbox_event가 있는 자기 스키마 */
    static final Map<String, String> OWN_SCHEMA = Map.of(COLLECTOR, "collection", WORKER, "analysis", API, "account");

    @Container
    static final PostgreSQLContainer PG = MigratedPostgres.container();

    static JdbcClient admin;
    static final Map<String, JdbcClient> services = new HashMap<>();

    @BeforeAll
    static void setUp() {
        MigratedPostgres.migrate(PG);
        admin = MigratedPostgres.superuser(PG);
        for (var role : SERVICES) {
            var password = MigratedPostgres.randomPassword();
            // 인프라 방식: 로그인 계정을 만들고 서비스 역할을 부여(바인드 변수 불가, 값은 UUID)
            admin.sql("CREATE ROLE " + login(role) + " LOGIN PASSWORD '" + password + "'").update();
            admin.sql("GRANT " + role + " TO " + login(role)).update();
            services.put(role, JdbcClient.create(MigratedPostgres.dataSource(PG, login(role), password)));
        }
    }

    @Test
    void 세_서비스_계정_모두_DDL_거부() {
        for (var role : SERVICES) {
            var db = services.get(role);
            var own = OWN_SCHEMA.get(role);

            assertDenied(db, "CREATE TABLE " + own + ".ddl_probe (x int)");
            assertDenied(db, "CREATE TABLE public.ddl_probe (x int)");
            assertDenied(db, "CREATE SCHEMA ddl_probe");
            assertDenied(db, "ALTER TABLE " + own + ".outbox_event ADD COLUMN ddl_probe int");
            assertDenied(db, "DROP TABLE " + own + ".outbox_event");
            // 대조: 자기 스키마 표는 읽고 쓸 수 있음
            assertAllowed(db, "SELECT 1 FROM " + own + ".outbox_event LIMIT 0");
            assertAllowed(db, "DELETE FROM " + own + ".outbox_event WHERE false");
        }
    }

    @Test
    void V1의_REVOKE_대상은_거부() {
        var api = services.get(API);
        for (var table : List.of("billing.credit_ledger", "admin.audit_log", "billing.feature_price",
                "billing.model_price", "query.category")) {
            assertDenied(api, noopUpdate(table));
            assertDenied(api, "DELETE FROM " + table + " WHERE false");
        }
        assertDenied(api, noopUpdate("account.project_version"));
        // 컬럼 단위: 지급량은 못 바꾸고 잔여량만 바꿈
        assertDenied(api, "UPDATE billing.credit_grant SET amount = amount WHERE false");
        assertAllowed(api, "UPDATE billing.credit_grant SET remaining = remaining WHERE false");
        // 대조: 원장은 추가는 됨(REVOKE가 UPDATE·DELETE만 막는지)
        assertThat(hasTablePrivilege(login(API), "billing.credit_ledger", "INSERT")).isTrue();

        var worker = services.get(WORKER);
        for (var table : List.of("analysis.forecast", "analysis.forecast_result", "analysis.state_change")) {
            assertDenied(worker, noopUpdate(table));
        }
        assertDenied(worker, noopUpdate("discovery.dict_entry"));
        assertDenied(worker, "DELETE FROM discovery.dict_entry WHERE false");
    }

    @Test
    void 다른_서비스_스키마는_v1_뷰만_읽힌다() {
        var api = services.get(API);
        assertAllowed(api, "SELECT 1 FROM analysis.round_topic_v1 LIMIT 0");
        assertAllowed(api, "SELECT 1 FROM discovery.topic_v1 LIMIT 0");
        assertDenied(api, "SELECT 1 FROM analysis.assessment LIMIT 0");
        assertDenied(api, "SELECT 1 FROM discovery.topic LIMIT 0");
        assertDenied(api, "SELECT 1 FROM collection.round_run_v1 LIMIT 0");   // 공개하지 않은 뷰

        var worker = services.get(WORKER);
        assertAllowed(worker, "SELECT 1 FROM collection.round_run_v1 LIMIT 0");
        assertAllowed(worker, "SELECT 1 FROM admin.policy_flag_v1 LIMIT 0");
        assertDenied(worker, "SELECT 1 FROM collection.round_run LIMIT 0");
        assertDenied(worker, "SELECT 1 FROM admin.policy_flag LIMIT 0");
        assertDenied(worker, "SELECT 1 FROM account.outbox_event LIMIT 0");

        var collector = services.get(COLLECTOR);
        assertAllowed(collector, "SELECT 1 FROM discovery.topic_v1 LIMIT 0");
        assertAllowed(collector, "SELECT 1 FROM admin.policy_flag_v1 LIMIT 0");
        assertDenied(collector, "SELECT 1 FROM discovery.topic LIMIT 0");
        assertDenied(collector, "SELECT 1 FROM admin.policy_flag LIMIT 0");
        assertDenied(collector, "SELECT 1 FROM analysis.round_topic_v1 LIMIT 0");
    }

    @Test
    void 파티션_함수는_lufilt_worker만_실행() {
        var ensure = "SELECT public.lufilt_ensure_daily_partitions('analysis.assessment', DATE '2026-01-01', 1)";
        var drop = "SELECT public.lufilt_drop_daily_partitions('analysis.assessment', DATE '2025-01-01')";

        var worker = services.get(WORKER);
        assertThat(worker.sql(ensure).query(Integer.class).single()).isEqualTo(1);
        assertAllowed(worker, drop);
        // 함수가 마이그레이션 계정 권한으로 만든 파티션에도 V1의 기본 권한이 적용됨
        assertThat(hasTablePrivilege(login(WORKER), "analysis.assessment_20260101", "SELECT,INSERT,UPDATE,DELETE")).isTrue();

        for (var role : List.of(API, COLLECTOR)) {
            assertDenied(services.get(role), ensure);
            assertDenied(services.get(role), drop);
        }
    }

    static String login(String role) {
        return role + "_login";
    }

    /** 표의 첫 컬럼을 자기 값으로 바꾸는 UPDATE(행은 바꾸지 않고 UPDATE 권한만 확인) */
    static String noopUpdate(String table) {
        var column = admin.sql("""
                        SELECT attname FROM pg_attribute
                         WHERE attrelid = ?::regclass AND attnum > 0 AND NOT attisdropped
                         ORDER BY attnum LIMIT 1""")
                .param(table).query(String.class).single();
        return "UPDATE " + table + " SET " + column + " = " + column + " WHERE false";
    }

    static boolean hasTablePrivilege(String user, String table, String privilege) {
        return admin.sql("SELECT has_table_privilege(?::name, ?::text, ?::text)")
                .params(user, table, privilege).query(Boolean.class).single();
    }

    static void execute(JdbcClient db, String sql) {
        if (sql.startsWith("SELECT")) {
            db.sql(sql).query().listOfRows();
        } else {
            db.sql(sql).update();
        }
    }

    static void assertDenied(JdbcClient db, String sql) {
        var e = catchThrowableOfType(DataAccessException.class, () -> execute(db, sql));
        assertThat(e).as(sql).isNotNull();
        assertThat(e.getMostSpecificCause())
                .as(sql)
                .isInstanceOfSatisfying(SQLException.class, cause -> assertThat(cause.getSQLState()).isEqualTo(DENIED));
    }

    static void assertAllowed(JdbcClient db, String sql) {
        assertThatCode(() -> execute(db, sql)).as(sql).doesNotThrowAnyException();
    }
}
