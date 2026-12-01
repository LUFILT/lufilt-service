// 테스트 전용 모듈: db/migration의 SQL을 Testcontainers PG18에 Flyway로 적용해 본다.
// 운영 적용은 PreSync Job이 공식 Flyway 이미지로 한다(이 모듈은 배포 산출물이 없음)
plugins {
    java
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencies {
    testImplementation(platform(libs.spring.boot.dependencies))
    testImplementation(libs.flyway.core)
    testImplementation(libs.flyway.database.postgresql)
    testImplementation(libs.postgresql)
    testImplementation(libs.testcontainers.postgresql)
    testImplementation(libs.testcontainers.junit.jupiter)
    testImplementation(libs.spring.jdbc)
    testImplementation(libs.assertj.core)
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
    // SQL 파일이 바뀌면 테스트를 다시 돌림
    inputs.dir("migration")
    systemProperty("lufilt.migrationDir", file("migration").absolutePath)
}
