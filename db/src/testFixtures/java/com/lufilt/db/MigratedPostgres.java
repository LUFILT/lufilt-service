package com.lufilt.db;

import org.flywaydb.core.Flyway;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

import javax.sql.DataSource;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 마이그레이션한 PostgreSQL 18. 테스트 실행(JVM)마다 컨테이너를 한 번 띄우고 테스트 클래스끼리 같이 쓴다(종료는 Testcontainers가 함).
 * <p>
 * 운영 DB 초기화 스크립트와 같은 순서로 준비한다(설계: 아키텍처 상세 'PostgreSQL 설정과 계정').
 * 마이그레이션 계정(lufilt_migrator: 로그인, DB 소유자, CREATEROLE 없음, 슈퍼유저 아님)과 서비스 역할(NOLOGIN)을 먼저 만들고,
 * 마이그레이션 계정으로 db/migration을 적용한다.
 * ALTER DEFAULT PRIVILEGES는 실행한 계정이 만든 객체에만 적용되므로 슈퍼유저로 적용하면 운영과 결과가 달라진다.
 * <p>
 * DB 초기화, 마이그레이션 적용, 로그인 계정 생성만 한다. 서비스별 코드는 두지 않는다.
 */
public final class MigratedPostgres {

    public static final String MIGRATOR = "lufilt_migrator";

    /** 운영 초기화 스크립트가 마이그레이션 전에 만드는 서비스 역할. V1의 역할 생성은 이 역할이 있어 건너뛴다 */
    private static final List<String> SERVICE_ROLES = List.of("lufilt_pipeline", "lufilt_api");

    private static final Pattern ROLE_NAME = Pattern.compile("[a-z_][a-z0-9_]*");

    private static final PostgreSQLContainer PG = new PostgreSQLContainer("postgres:18");
    private static final Flyway FLYWAY;

    static {
        PG.start();
        FLYWAY = migrate();
    }

    private MigratedPostgres() {
    }

    /** 마이그레이션 결과 확인용 */
    public static Flyway flyway() {
        return FLYWAY;
    }

    /** 인프라 관리자(슈퍼유저) 연결. 로그인 계정 생성과 카탈로그 확인용 */
    public static DataSource superuser() {
        return dataSource(PG.getUsername(), PG.getPassword());
    }

    /**
     * 인프라 방식대로 로그인 계정을 만들고 역할을 부여한다:
     * {@code CREATE ROLE <계정> LOGIN PASSWORD ...; GRANT <역할> TO <계정>;}
     * 계정 이름은 역할 이름 뒤에 무작위 값을 붙여 테스트 클래스끼리 겹치지 않게 하고, 비밀번호는 매번 무작위로 만든다.
     */
    public static Login createLogin(String role) {
        if (!ROLE_NAME.matcher(role).matches()) {
            throw new IllegalArgumentException("역할 이름 형식이 아님: " + role);
        }
        var username = role + "_" + UUID.randomUUID().toString().substring(0, 8);
        var password = randomPassword();
        var admin = JdbcClient.create(superuser());
        // CREATE ROLE, GRANT는 바인드 변수를 못 씀. 역할 이름은 위에서 형식을 확인했고 나머지는 무작위 값
        admin.sql("CREATE ROLE " + username + " LOGIN PASSWORD '" + password + "'").update();
        admin.sql("GRANT " + role + " TO " + username).update();
        return new Login(PG.getJdbcUrl(), username, password);
    }

    /** 로그인 계정. toString은 비밀번호를 가린다 */
    public record Login(String url, String username, String password) {

        public DataSource dataSource() {
            return MigratedPostgres.dataSource(username, password);
        }

        @Override
        public String toString() {
            return "Login[url=" + url + ", username=" + username + ", password=****]";
        }
    }

    private static Flyway migrate() {
        var password = randomPassword();
        var admin = JdbcClient.create(superuser());
        admin.sql("CREATE ROLE " + MIGRATOR + " LOGIN PASSWORD '" + password + "'").update();
        admin.sql("ALTER DATABASE " + PG.getDatabaseName() + " OWNER TO " + MIGRATOR).update();
        for (var role : SERVICE_ROLES) {
            admin.sql("CREATE ROLE " + role + " NOLOGIN").update();
        }

        var flyway = Flyway.configure()
                .dataSource(dataSource(MIGRATOR, password))
                .locations("classpath:db/migration")
                .load();
        flyway.migrate();
        return flyway;
    }

    private static String randomPassword() {
        return UUID.randomUUID().toString();
    }

    private static DataSource dataSource(String user, String password) {
        var ds = new PGSimpleDataSource();
        ds.setUrl(PG.getJdbcUrl());
        ds.setUser(user);
        ds.setPassword(password);
        return ds;
    }
}
