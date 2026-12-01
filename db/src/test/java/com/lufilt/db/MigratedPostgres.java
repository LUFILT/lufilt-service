package com.lufilt.db;

import org.flywaydb.core.Flyway;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

import javax.sql.DataSource;
import java.util.UUID;

/**
 * 운영과 같이 마이그레이션 계정(lufilt_migrator: 로그인, DB 소유자, CREATEROLE, 슈퍼유저 아님)으로 db/migration을 적용한다.
 * ALTER DEFAULT PRIVILEGES는 실행한 계정이 만든 객체에만 적용되므로 슈퍼유저로 적용하면 운영과 결과가 달라진다.
 */
final class MigratedPostgres {

    static final String MIGRATOR = "lufilt_migrator";

    private MigratedPostgres() {
    }

    static PostgreSQLContainer container() {
        return new PostgreSQLContainer("postgres:18");
    }

    /** 테스트 비밀번호는 실행할 때마다 새로 만든다(코드에 고정 값을 두지 않음) */
    static String randomPassword() {
        return UUID.randomUUID().toString();
    }

    static DataSource dataSource(PostgreSQLContainer pg, String user, String password) {
        var ds = new PGSimpleDataSource();
        ds.setUrl(pg.getJdbcUrl());
        ds.setUser(user);
        ds.setPassword(password);
        return ds;
    }

    /** 인프라 관리자 연결(로그인 계정 생성, 카탈로그 확인용) */
    static JdbcClient superuser(PostgreSQLContainer pg) {
        return JdbcClient.create(dataSource(pg, pg.getUsername(), pg.getPassword()));
    }

    static Flyway migrate(PostgreSQLContainer pg) {
        var password = randomPassword();
        var admin = superuser(pg);
        // CREATE ROLE·ALTER DATABASE는 바인드 변수를 못 씀. 값은 UUID와 컨테이너 DB 이름뿐
        admin.sql("CREATE ROLE " + MIGRATOR + " LOGIN CREATEROLE PASSWORD '" + password + "'").update();
        admin.sql("ALTER DATABASE " + pg.getDatabaseName() + " OWNER TO " + MIGRATOR).update();

        var flyway = Flyway.configure()
                .dataSource(dataSource(pg, MIGRATOR, password))
                .locations("filesystem:" + System.getProperty("lufilt.migrationDir"))
                .load();
        flyway.migrate();
        return flyway;
    }
}
