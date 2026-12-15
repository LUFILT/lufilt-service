// 마이그레이션 SQL(db/migration)과 운영 마이그레이션 실행기
// - main: Migrate. installDist 결과(lib/)로 마이그레이션 이미지(db/Dockerfile)를 만들어 PreSync Job이 실행
// 운영 적용은 db/Dockerfile로 만든 Flyway 이미지(공식 이미지 + SQL)를 PreSync Job이 실행
// - test: V1, V2 적용과 서비스 계정 권한 검증
// - testFixtures: 마이그레이션한 PG18과 서비스 로그인 계정을 다른 모듈 테스트에 제공
plugins {
    java
    application
    `java-test-fixtures`
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

application {
    mainClass = "com.lufilt.db.Migrate"
}

dependencies {
    // 운영 마이그레이션(Migrate): Flyway와 PostgreSQL 드라이버만
    implementation(platform(libs.spring.boot.dependencies))
    implementation(libs.flyway.core)
    runtimeOnly(libs.flyway.database.postgresql)
    runtimeOnly(libs.postgresql)

    // MigratedPostgres 공개 메서드에 드러나는 타입(Flyway)만 api
    testFixturesApi(platform(libs.spring.boot.dependencies))
    testFixturesApi(libs.flyway.core)
    testFixturesImplementation(libs.flyway.database.postgresql)
    testFixturesImplementation(libs.postgresql)
    testFixturesImplementation(libs.testcontainers.postgresql)
    testFixturesImplementation(libs.spring.jdbc)

    testImplementation(libs.spring.jdbc)
    testImplementation(libs.assertj.core)
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

// SQL을 클래스패스 db/migration으로 넣음. 운영(Migrate)과 테스트(testFixtures는 main을 씀)가 같은 위치를 읽음
// testFixtures에도 넣으면 같은 버전 파일이 두 번 잡혀 Flyway가 실패하므로 main에만 넣음
tasks.named<ProcessResources>("processResources") {
    from("migration") {
        into("db/migration")
    }
}

tasks.test {
    useJUnitPlatform()
    jvmArgs("-Duser.timezone=UTC")   // 앱 main()과 같이 UTC(테스트는 main을 거치지 않음)
}
