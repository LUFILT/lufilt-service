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

    // outbox, LISTEN, 멱등 소비 도우미가 컴파일에만 씀. 실제 의존성은 서비스가 스타터로 가져옴
    compileOnly(libs.spring.jdbc)
    compileOnly(libs.spring.kafka)
    compileOnly(libs.jackson.databind)
    compileOnly(libs.postgresql)
    compileOnly(libs.slf4j.api)
    compileOnly(libs.shedlock.spring)
    compileOnly(libs.shedlock.provider.jdbc.template)
    compileOnly(libs.spring.boot.jdbc)   // DataSourceProperties, @ConfigurationProperties
    compileOnly(libs.jakarta.validation.api)   // 설정 검증 애너테이션. 검증 실행은 서비스의 validation 스타터가 함
    compileOnly(libs.lombok)
    annotationProcessor(platform(libs.spring.boot.dependencies))
    annotationProcessor(libs.lombok)
    annotationProcessor(libs.spring.boot.configuration.processor)   // lufilt.messaging 설정 자동 완성
    // 다른 모듈 테스트와 같이 쓰는 Kafka 컨테이너, 서비스 테스트 속성, 왕복 테스트
    // 공개 메서드에 드러나는 타입(DynamicPropertyRegistry)만 api
    testFixturesApi(platform(libs.spring.boot.dependencies))
    testFixturesApi(libs.spring.test)
    testFixturesImplementation(testFixtures(project(":db")))
    testFixturesImplementation(libs.testcontainers.kafka)
    testFixturesImplementation(libs.spring.jdbc)
    testFixturesImplementation(libs.spring.kafka)
    testFixturesImplementation(libs.jackson.databind)
    testFixturesImplementation(libs.junit.jupiter)
    testFixturesImplementation(libs.assertj.core)
    testFixturesImplementation(libs.awaitility)

    testImplementation(testFixtures(project(":db")))   // 마이그레이션한 PG18과 서비스 로그인 계정
    testImplementation(libs.spring.jdbc)
    testImplementation(libs.spring.kafka)
    testImplementation(libs.jackson.databind)
    testImplementation(libs.postgresql)
    testImplementation(libs.shedlock.spring)
    testImplementation(libs.shedlock.provider.jdbc.template)
    testImplementation(libs.awaitility)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertj.core)
    testImplementation(libs.archunit.junit6)   // 메시징 모듈 경계 검사(ArchitectureTest)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
    jvmArgs("-Duser.timezone=UTC")   // 앱 main()과 같이 UTC(테스트는 main을 거치지 않음)
}
