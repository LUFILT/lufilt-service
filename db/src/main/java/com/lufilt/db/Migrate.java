package com.lufilt.db;

import org.flywaydb.core.Flyway;

/**
 * 운영 마이그레이션. Argo CD PreSync Job이 마이그레이션 계정(lufilt_migrator)으로 실행한다(이미지: db/Dockerfile).
 * 접속 정보는 환경 변수 FLYWAY_URL, FLYWAY_USER, FLYWAY_PASSWORD로 받는다.
 * 테스트(MigratedPostgres)도 같은 설정({@link #flyway})으로 적용해 운영과 같은 방식으로 검증한다.
 */
public final class Migrate {

    private Migrate() {
    }

    public static void main(String[] args) {
        flyway(requiredEnv("FLYWAY_URL"), requiredEnv("FLYWAY_USER"), requiredEnv("FLYWAY_PASSWORD")).migrate();
    }

    /** 클래스패스 db/migration을 적용하는 Flyway. DB에 접속하지 못하면 기다렸다가 10번까지 다시 시도한다 */
    public static Flyway flyway(String url, String user, String password) {
        return Flyway.configure()
                .dataSource(url, user, password)
                .locations("classpath:db/migration")
                .connectRetries(10)
                .load();
    }

    private static String requiredEnv(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " 환경 변수가 없음");
        }
        return value;
    }
}
