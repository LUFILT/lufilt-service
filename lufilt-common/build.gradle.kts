plugins {
    `java-library`
    `java-test-fixtures`
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencies {
    implementation(platform(libs.spring.boot.dependencies))

    // outbox·LISTEN 도우미가 컴파일에만 씀. 실제 의존성은 서비스가 스타터로 가져옴
    compileOnly(libs.spring.jdbc)
    compileOnly(libs.spring.kafka)
    compileOnly(libs.jackson.databind)
    compileOnly(libs.postgresql)
    compileOnly(libs.slf4j.api)

    // 다른 모듈 테스트와 같이 쓰는 Kafka 컨테이너
    testFixturesImplementation(platform(libs.spring.boot.dependencies))
    testFixturesImplementation(libs.testcontainers.kafka)

    testImplementation(testFixtures(project(":db")))   // 마이그레이션한 PG18과 서비스 로그인 계정
    testImplementation(libs.spring.jdbc)
    testImplementation(libs.spring.kafka)
    testImplementation(libs.jackson.databind)
    testImplementation(libs.postgresql)
    testImplementation(libs.awaitility)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertj.core)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}
